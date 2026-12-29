/* FF MUSIC STEADY's recorder (pd_ffmusic.h): the app's FfMusicRenderer / M4aSongs / M4aLoopWatch / M4aLoopSplice in C,
 * over a private mGBA session of the same ROM (pk_sound_renderer.c's way: never the player's game, save or video).
 * GPL-3.0 (see NOTICE). */
#include "pd_ffmusic.h"
#include "pk_gb_audio.h"

#include <errno.h>
#include <stdbool.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>

#include <mgba/core/blip_buf.h>
#include <mgba/core/config.h>
#include <mgba/core/core.h>
#include <mgba/core/log.h>
#include <mgba-util/vfs.h>
#include <mgba/internal/arm/arm.h>
#include <mgba/internal/arm/isa-inlines.h>
#include <mgba/internal/gb/gb.h>
#include <mgba/internal/gb/io.h>
#include <mgba/internal/sm83/sm83.h>

#include "pk_call.h"

#ifdef _WIN32
#include <windows.h>
#include <direct.h>
typedef CRITICAL_SECTION pd_lock;
static void lock_init(pd_lock* l) { InitializeCriticalSection(l); }
static void lock_on(pd_lock* l) { EnterCriticalSection(l); }
static void lock_off(pd_lock* l) { LeaveCriticalSection(l); }
static void lock_free(pd_lock* l) { DeleteCriticalSection(l); }
static void nap(int ms) { Sleep((DWORD) ms); }
static int make_dir(const char* p) { return _mkdir(p); }
#else
#include <pthread.h>
#include <time.h>
#include <unistd.h>
typedef pthread_mutex_t pd_lock;
static void lock_init(pd_lock* l) { pthread_mutex_init(l, NULL); }
static void lock_on(pd_lock* l) { pthread_mutex_lock(l); }
static void lock_off(pd_lock* l) { pthread_mutex_unlock(l); }
static void lock_free(pd_lock* l) { pthread_mutex_destroy(l); }
static void nap(int ms) {
    struct timespec t = { ms / 1000, (long) (ms % 1000) * 1000000L };
    nanosleep(&t, NULL);
}
static int make_dir(const char* p) { return mkdir(p, 0755); }
#endif

uint32_t pd_ffm_bgm_player(pd_ffm_read_fn read, void* ctx);

#define ROM_BASE 0x08000000u
#define MAX_SONGS 4096
#define ALT (1 << 16)
#define QUEUE 64
#define CAPTURE_SECONDS 100 /* FfMusicCache.CAPTURE_SECONDS */
#define BOOT_FRAMES 300
#define MAX_BOOT_FRAMES 1800
#define START_FRAMES 30
#define SAFE_CALL_FRAMES 60
#define ATTEMPTS 2
#define LOOP_TAIL_SECONDS 3
#define WATCHDOG_FRAMES (60 * (CAPTURE_SECONDS + 5))

/* ---- M4aSongs.locate: m4aSongNumStart by its code, gSongTable from its literal pool ---- */

struct sig {
    const char* pattern;
    int tableLdr, altLdr, viaCall;
    uint32_t headerXor;
    const char* callee;
};
static const struct sig SIGS[] = {
    { "00b581b00004000c6946........00990968........01b001bc0047", 4, -1, 10, 0, "0004400b..4a" },
    { "00b50004074a0849400b401883885900c918890089180a680168101c00f0a2fb", 6, -1, -1, 0, "" },
    { "00b5..4b0004400bc018828853009b18..4a9b000168d058........01bc0047", 2, -1, -1, 0, "" },
    { "00b5..4a03045b0b9b1899884a005218..4992008858..4a416b914202d11968........01bc0047", 2, -1, -1, 0, "" },
    { "00b5..4ac3009b1899884a005218..4992008858..4a416b914202d11968........01bc0047", 2, -1, -1, 0, "" },
    { "000430b5000c002916d0..4d2b685a1c12d02a0000210c3206e00c3213000c3b1b6801315c1c07d08342f6d1"
      "4b005b189b000433eb1802e0..4bc000c31899884a005218..4992008858..4a416b914202d11968........30bc01bc0047",
      0x38, 0x0A, -1, 0, "" },
    { "00b50004..4a..49400b401883885900c918890089180a680168802000064140101c", 6, -1, -1, 0x80000000u, "" },
    { "000410b5040c002810d1..4a..4891884b005b189b00c058..4b416b994202d11168........10bc01bc0047"
      "........00280dd0..4ae400131999884b005b18", 0x0A, -1, -1, 0, "" },
};

static uint16_t u16(const uint8_t* b, size_t i) { return (uint16_t) (b[i] | b[i + 1] << 8); }
static uint32_t u32(const uint8_t* b, size_t i) {
    return (uint32_t) b[i] | (uint32_t) b[i + 1] << 8 | (uint32_t) b[i + 2] << 16 | (uint32_t) b[i + 3] << 24;
}
static int hexv(char c) { return c >= 'a' ? c - 'a' + 10 : c - '0'; }

static bool match_at(const uint8_t* rom, size_t size, size_t at, const char* p) {
    size_t n = strlen(p) / 2;
    if (at + n > size) return false;
    for (size_t k = 0; k < n; k++) {
        int b = rom[at + k];
        if (p[2 * k] != '.' && (b >> 4) != hexv(p[2 * k])) return false;
        if (p[2 * k + 1] != '.' && (b & 15) != hexv(p[2 * k + 1])) return false;
    }
    return true;
}
static long find_pattern(const uint8_t* rom, size_t size, const char* p) {
    size_t n = strlen(p) / 2;
    int first = hexv(p[0]) << 4 | hexv(p[1]); // every signature starts with a whole byte
    for (size_t i = 0; i + n <= size; i += 2)
        if (rom[i] == first && match_at(rom, size, i, p)) return (long) i;
    return -1;
}
static long callee_of(const uint8_t* rom, size_t size, long fn, const struct sig* s) {
    long at = fn + s->viaCall;
    if (at + 4 > (long) size) return -1;
    int hi = u16(rom, (size_t) at), lo = u16(rom, (size_t) at + 2);
    if (hi >> 11 != 0x1E || lo >> 11 != 0x1F) return -1;
    int off = ((int) ((uint32_t) (hi & 0x7FF) << 21) >> 9) | (lo & 0x7FF) << 1;
    long target = at + 4 + off;
    if (target < 0 || !match_at(rom, size, (size_t) target, s->callee)) return -1;
    return target;
}
static bool literal(const uint8_t* rom, size_t size, long fn, int off, uint32_t* out) {
    if (fn + off + 2 > (long) size) return false;
    int ins = u16(rom, (size_t) (fn + off));
    if (ins >> 11 != 9) return false;
    long addr = ((fn + off + 4) & ~3L) + (ins & 0xFF) * 4;
    if (addr + 4 > (long) size) return false;
    *out = u32(rom, (size_t) addr);
    return true;
}

struct song {
    uint32_t header; // ROM offset
    int id;
};

struct songs {
    uint32_t numStart, table, spin;
    struct song* list; // sorted by header
    int count;
};

static int by_header(const void* a, const void* b) {
    uint32_t x = ((const struct song*) a)->header, y = ((const struct song*) b)->header;
    return x < y ? -1 : x > y;
}

static bool locate(const uint8_t* rom, size_t size, struct songs* out) {
    memset(out, 0, sizeof *out);
    long at = -1;
    const struct sig* s = NULL;
    for (size_t i = 0; i < sizeof SIGS / sizeof *SIGS && at < 0; i++) {
        long f = find_pattern(rom, size, SIGS[i].pattern);
        if (f >= 0 && (SIGS[i].viaCall < 0 || callee_of(rom, size, f, &SIGS[i]) >= 0)) {
            at = f;
            s = &SIGS[i];
        }
    }
    if (at < 0) return false;
    uint32_t table;
    if (!literal(rom, size, s->viaCall < 0 ? at : callee_of(rom, size, at, s), s->tableLdr, &table)) return false;
    if (table < ROM_BASE || table - ROM_BASE >= size) return false;
    size_t t = table - ROM_BASE;
    out->list = calloc(2 * MAX_SONGS, sizeof *out->list);
    if (!out->list) return false;
    int n = 0;
    for (; n < MAX_SONGS && t + n * 8 + 8 <= size; n++) {
        uint32_t header = u32(rom, t + n * 8) ^ s->headerXor;
        if (header < ROM_BASE || header - ROM_BASE >= size) break;
        out->list[out->count++] = (struct song) { header - ROM_BASE, n };
    }
    uint32_t alt;
    if (s->altLdr >= 0 && literal(rom, size, at, s->altLdr, &alt) && alt >= ROM_BASE) {
        size_t e = alt - ROM_BASE;
        for (int k = 0; e + 12 <= size && k < MAX_SONGS; k++, e += 12) {
            uint32_t num = u32(rom, e), header = u32(rom, e + 4);
            if (num == 0xFFFFFFFFu || num > 0xFFFF || header < ROM_BASE || header - ROM_BASE >= size) break;
            out->list[out->count++] = (struct song) { header - ROM_BASE, (int) num | ALT };
        }
    }
    // A header listed twice keeps its first id (the main table's, as M4aSongs' map does): a stable sort.
    for (int i = 1; i < out->count; i++) {
        struct song v = out->list[i];
        int j = i - 1;
        while (j >= 0 && out->list[j].header > v.header) {
            out->list[j + 1] = out->list[j];
            j--;
        }
        out->list[j + 1] = v;
    }
    for (size_t i = 0; i + 2 <= size; i += 2)
        if (rom[i] == 0xFE && rom[i + 1] == 0xE7) {
            out->spin = ROM_BASE + (uint32_t) i;
            break;
        }
    out->numStart = ROM_BASE + (uint32_t) at; // even: pk_call runs it as Thumb
    out->table = table;
    return n > 0;
}

static int song_id(const struct songs* s, uint32_t header) {
    int lo = 0, hi = s->count - 1;
    while (lo <= hi) {
        int mid = (lo + hi) / 2;
        if (s->list[mid].header == header) {
            while (mid > 0 && s->list[mid - 1].header == header) mid--;
            return s->list[mid].id;
        }
        if (s->list[mid].header < header) lo = mid + 1;
        else hi = mid - 1;
    }
    return -1;
}

/* ---- the render session ---- */

struct pd_ffm {
    uint8_t* rom;
    size_t size;
    int rate;
    char dir[900];
    struct songs songs;
    const struct pd_ffm_gb* gb; // a Game Boy game's music (pd_ffm_open_gb), else the m4a engine's
    pd_lock lock;
    uint32_t queue[QUEUE];
    int queued;
    uint32_t never[256];
    int nevers;
    volatile int stop;
#ifdef _WIN32
    HANDLE thread;
#else
    pthread_t thread;
#endif
    // the render thread's own
    struct mCore* core;
    bool parked; // its main loop on the ROM's `b .`
    struct VFile* vf;
    struct pk_gb_audio gbAudio; // a Game Boy game's sound (zeroed for a GBA one)
    color_t* video;
    int16_t* buf;      // a recording, interleaved
    size_t bufFrames;  // its room, in stereo frames
    int* frameStart;   // each rendered frame's first stereo frame in buf
};

static int core_read(void* ctx, uint32_t addr, void* out, int n) {
    struct mCore* core = ctx;
    uint8_t* o = out;
    for (int i = 0; i < n; i++) o[i] = (uint8_t) core->busRead8(core, addr + (uint32_t) i);
    return 1;
}
static uint32_t core_key(struct mCore* core) { return pd_ffm_live_key(core_read, core); }

static bool session_open(struct pd_ffm* f) {
    f->vf = VFileFromConstMemory(f->rom, f->size);
    if (!f->vf) return false;
    struct mCore* core = mCoreFindVF(f->vf);
    if (!core || !core->init(core)) {
        if (core) core->deinit(core);
        f->vf->close(f->vf);
        f->vf = NULL;
        return false;
    }
    mCoreInitConfig(core, NULL);
    unsigned w, h;
    core->desiredVideoDimensions(core, &w, &h);
    f->video = calloc((size_t) w * h, sizeof(color_t));
    if (!f->video || !core->loadROM(core, f->vf)) {
        mCoreConfigDeinit(&core->config);
        core->deinit(core);
        f->vf->close(f->vf); // a ROM the core refused stays ours
        free(f->video);
        f->video = NULL;
        f->vf = NULL;
        return false;
    }
    core->setVideoBuffer(core, f->video, w);
    core->setAudioBufferSize(core, 2048);
    blip_set_rates(core->getAudioChannel(core, 0), core->frequency(core), f->rate);
    blip_set_rates(core->getAudioChannel(core, 1), core->frequency(core), f->rate);
    // A Game Boy game's sound as it plays (pd_libretro.c): not through mGBA's own resampling, which pops, nor at its full
    // volume, which clips. Neither may be in a recording: FF crackled while 1x didn't.
    if (pk_gb_audio_attach(&f->gbAudio, core, f->rate)) core->opts.volume = ((struct GB*) core->board)->audio.masterVolume = PK_GB_VOLUME;
    core->reset(core);
    f->core = core;
    f->parked = false;
    return true;
}

static void session_close(struct pd_ffm* f) {
    if (!f->core) return;
    pk_gb_audio_detach(&f->gbAudio, f->core);
    mCoreConfigDeinit(&f->core->config);
    f->core->deinit(f->core); // closes the ROM's VFile
    f->core = NULL;
    f->vf = NULL;
    free(f->video);
    f->video = NULL;
}

/* One frame; its sound appended at buf[*pos] (stereo frames), up to [cap]. Returns the frames it made. */
static int frame(struct pd_ffm* f, int16_t* out, size_t cap) {
    struct mCore* core = f->core;
    core->runFrame(core);
    if (f->gbAudio.left) {
        int got = out && cap ? pk_gb_audio_read(&f->gbAudio, out, cap > 0x4000 ? 0x4000 : (int) cap) : 0;
        int16_t drop[2 * 1024]; // what didn't fit, or a frame nobody keeps
        while (pk_gb_audio_read(&f->gbAudio, drop, 1024) > 0) { }
        return got;
    }
    struct blip_t* l = core->getAudioChannel(core, 0);
    struct blip_t* r = core->getAudioChannel(core, 1);
    int avail = blip_samples_avail(l);
    if (!out) {
        int16_t scratch[2 * 4096];
        while (avail > 0) {
            int n = avail > 4096 ? 4096 : avail;
            blip_read_samples(l, scratch, n, 1);
            blip_read_samples(r, scratch + 1, n, 1);
            avail -= n;
        }
        return 0;
    }
    if ((size_t) avail > cap) avail = (int) cap;
    if (avail > 0) {
        blip_read_samples(l, out, avail, 1);
        blip_read_samples(r, out + 1, avail, 1);
    }
    // what didn't fit is dropped
    int16_t scratch[2 * 1024];
    int rest;
    while ((rest = blip_samples_avail(l)) > 0) {
        int n = rest > 1024 ? 1024 : rest;
        blip_read_samples(l, scratch, n, 1);
        blip_read_samples(r, scratch + 1, n, 1);
    }
    return avail;
}

/* Parks the main loop on the ROM's `b .` (pk_sound_renderer.c's pk_api_sound_park_gba): the VBlank IRQ keeps the
 * sound engine going, the game can't change songs. */
static bool park(struct pd_ffm* f) {
    struct mCore* core = f->core;
    struct ARMCore* cpu = (struct ARMCore*) core->cpu;
    if (!f->songs.spin) return false;
    for (int i = 0; i < 5000000; i++) {
        if ((cpu->privilegeMode == MODE_SYSTEM || cpu->privilegeMode == MODE_USER) && !cpu->cpsr.i && !cpu->halted &&
            (core->busRead16(core, 0x04000208) & 1) && (core->busRead16(core, 0x04000200) & 1) &&
            (core->busRead16(core, 0x04000004) & 8)) {
            cpu->gprs[ARM_PC] = (int32_t) (f->songs.spin & ~1u);
            _ARMSetMode(cpu, MODE_THUMB);
            ThumbWritePC(cpu);
            f->parked = true;
            return true;
        }
        core->step(core);
    }
    return false;
}

static bool force_song(struct pd_ffm* f, int id) {
    const uint32_t args[4] = { (uint32_t) (id & 0xFFFF), (id & ALT) ? 1u : 0u, 0, 0 };
    // Off the interrupt handler the frame may have ended in, as pk_sound_renderer.c.
    if (f->parked && !pk_call_to_park(f->core, f->songs.spin)) return false;
    for (int i = 0; i < SAFE_CALL_FRAMES; i++) {
        if (pk_call(f->core, f->songs.numStart & ~1u, args, NULL)) return true;
        frame(f, NULL, 0);
    }
    return false;
}

/* ---- M4aLoopWatch: the BGM's first track jumping back through a GOTO ---- */

struct loopwatch {
    uint32_t* history; // per frame: the first track's place in its main command stream, 0 = unreadable
    int frames, track, firstGoto, start, end;
};
#define TRACK_COUNT 0x08u
#define TRACKS 0x2Cu
#define TRACK_SIZE 0x50u
#define PATTERN_LEVEL 0x02u
#define CMD_PTR 0x40u
#define PATTERN_STACK 0x44u
#define GOTO_SCAN 128

static int ram(uint32_t a) { return (a >= 0x02000000u && a < 0x02040000u) || (a >= 0x03000000u && a < 0x03008000u); }
static int in_rom(uint32_t a, size_t size) { return a >= ROM_BASE && a - ROM_BASE < size; }

static uint32_t main_pos(struct pd_ffm* f, struct loopwatch* w) {
    struct mCore* core = f->core;
    uint32_t bgm = pd_ffm_bgm_player(core_read, core);
    if (!bgm) return 0;
    uint32_t tracks = core->busRead32(core, bgm + TRACKS);
    if (!ram(tracks)) return 0;
    if (w->track < 0) {
        int count = core->busRead8(core, bgm + TRACK_COUNT);
        if (count > 16) count = 16;
        for (int i = 0; i < count && w->track < 0; i++)
            if (core->busRead8(core, tracks + (uint32_t) i * TRACK_SIZE) & 0x80) w->track = i;
        if (w->track < 0) return 0;
    }
    uint32_t t = tracks + (uint32_t) w->track * TRACK_SIZE;
    uint32_t pos = core->busRead8(core, t + PATTERN_LEVEL) == 0 ? core->busRead32(core, t + CMD_PTR)
                                                               : core->busRead32(core, t + PATTERN_STACK);
    return in_rom(pos, f->size) ? pos : 0;
}

static uint32_t goto_target(struct pd_ffm* f, uint32_t prev, uint32_t now) {
    struct mCore* core = f->core;
    uint8_t b[GOTO_SCAN];
    for (int i = 0; i < GOTO_SCAN; i++) b[i] = (uint8_t) core->busRead8(core, prev + (uint32_t) i);
    for (int i = 0; i + 5 <= GOTO_SCAN; i++) {
        if (b[i] != 0xB2) continue;
        uint32_t p = u32(b, (size_t) i + 1);
        if (in_rom(p, f->size) && p <= now && p < prev + (uint32_t) i) return p;
    }
    return 0;
}

static void watch_frame(struct pd_ffm* f, struct loopwatch* w) {
    int fr = w->frames;
    uint32_t main = main_pos(f, w);
    w->history[w->frames++] = main;
    if (w->end >= 0 || fr == 0) return;
    uint32_t prev = w->history[fr - 1];
    if (!main || !prev || main >= prev) return;
    uint32_t target = goto_target(f, prev, main);
    if (!target) return;
    int crossed = -1;
    for (int i = 0; i < fr; i++)
        if (w->history[i] > target) {
            crossed = i;
            break;
        }
    if (crossed > 0 && w->history[crossed - 1] && w->history[crossed - 1] <= target) {
        w->start = crossed;
        w->end = fr;
    } else if (w->firstGoto >= 0) {
        w->start = w->firstGoto;
        w->end = fr;
    } else {
        w->firstGoto = fr;
    }
}

/* M4aLoopSplice.clip: the loop from a second in, its length tuned to the sample. In stereo frames. */
static bool loop_splice(const int16_t* pcm, int total, int loopStart, int loopEnd, int rate, int* from, int* len) {
    int p0 = loopEnd - loopStart, w = rate / 10, r = rate / 60 * 3;
    if (p0 <= r + w) return false;
    int s = loopStart + rate;
    if (s + p0 + r + w > total) s = total - p0 - r - w;
    if (s < loopStart) return false;
    int best = p0;
    long long bestErr = -1;
    for (int p = p0 - r; p <= p0 + r; p++) {
        long long err = 0;
        for (int i = 0; i < w * 2 && (bestErr < 0 || err < bestErr); i++) {
            long long d = (long long) pcm[s * 2 + i] - pcm[(s + p) * 2 + i];
            err += d * d;
        }
        if (bestErr < 0 || err < bestErr) {
            bestErr = err;
            best = p;
        }
    }
    *from = s;
    *len = best;
    return true;
}

static bool write_clip(struct pd_ffm* f, uint32_t key, const int16_t* intro, int introFrames, const int16_t* loop,
                       int loopFrames) {
    char path[1024], tmp[1040];
    pd_ffm_clip_path(f->dir, key, path, sizeof path);
    snprintf(tmp, sizeof tmp, "%s.tmp", path);
    FILE* o = fopen(tmp, "wb");
    if (!o) return false;
    uint8_t head[16] = { 'P', 'D', 'F', 'M' };
    uint32_t v[3] = { (uint32_t) f->rate, (uint32_t) introFrames, (uint32_t) loopFrames };
    memcpy(head + 4, v, 12);
    bool ok = fwrite(head, 1, 16, o) == 16 && fwrite(intro, 4, (size_t) introFrames, o) == (size_t) introFrames &&
              fwrite(loop, 4, (size_t) loopFrames, o) == (size_t) loopFrames;
    if (fclose(o)) ok = false;
    if (ok) {
        remove(path); // Windows' rename won't replace a file
        ok = !rename(tmp, path);
    }
    if (!ok) remove(tmp);
    if (ok && f->gb) { // the same song recorded before 1.7.2, with the crackle (pd_ffm_clip_path)
        snprintf(tmp, sizeof tmp, "%s/song_%07x.pdfm", f->dir, (unsigned) key);
        remove(tmp);
    }
    return ok;
}

static bool clip_there(struct pd_ffm* f, uint32_t key) {
    char path[1024];
    pd_ffm_clip_path(f->dir, key, path, sizeof path);
    struct stat st;
    return !stat(path, &st) && st.st_size > 16;
}

static void never(struct pd_ffm* f, uint32_t key) {
    lock_on(&f->lock);
    if (f->nevers < (int) (sizeof f->never / sizeof *f->never)) f->never[f->nevers++] = key;
    lock_off(&f->lock);
}

enum { REC_CACHED, REC_ENDED, REC_FAILED, REC_STOPPED };

/* ---- the Game Boy games (the app's Gen1Music, Gen1MusicRenderer, Gen1LoopWatch) ---- */

enum { GBM_GEN1, GBM_CRYSTAL, GBM_POLISHED };
struct pd_ffm_gb {
    const char* sha1;
    int kind;
    uint16_t playMusic; // PlayMusic in bank 0: Gen 1 a = id, c = bank; Crystal's engine the id in DE
    uint16_t spin;      // a `jr @` nothing jumps to, or two WRAM bytes the parked game never touches (written there)
    uint16_t channel1;  // Crystal's engine: wChannel1
};
#define GEN1(sha, play, spin) { sha, GBM_GEN1, play, spin, 0 }
#define CRYSTAL(sha, play, spin) { sha, GBM_CRYSTAL, play, spin, 0xC101 }
#define GOLD(sha, play, spin) { sha, GBM_CRYSTAL, play, spin, 0xC001 }
#define POLISHED(sha, play, spin) { sha, GBM_POLISHED, play, spin, 0xCB7F }
#define POLISHED_V330(sha, play, spin) { sha, GBM_POLISHED, play, spin, 0xC2F5 }
/* Gen1Music.kt's carts, keep in step. */
static const struct pd_ffm_gb GB_SONGS[] = {
    GEN1("cc7d03262ebfaf2f06772c1a480c7d9d5f4a38e1", 0x2211, 0x1757), // Yellow
    GEN1("8e3d5a2b508ad832b86ae1dea72dd6d646b634c0", 0x21FF, 0x1745), // Yellow Gen II Graphics V1.1
    GEN1("42f3714eec6eca25200d42461ff08d57c98f6d1d", 0x2216, 0x1757), // Yellow DE
    GEN1("0aceec0ef7aa2ca5aa831554598d91f61a925591", 0x220D, 0x1754), // Yellow FR
    GEN1("05bb8e99f24d498613930949730afa8024e77d08", 0x2211, 0x1757), // Yellow IT
    GEN1("1dc242039218fba50928d1afb66b70565b6b9daf", 0x2210, 0x1757), // Yellow ES
    GEN1("2ac87de42afc70ef6016805acb3b206644417f97", 0x21AE, 0x1763), // Yellow Legacy v1.0.10
    GEN1("ea9bcae617fdf159b045185467ae58b2e4a48b9a", 0x23A1, 0xCD39), // Red
    GEN1("ad1adc824456f593f5bdb4cbfeb0ec12b24abb6d", 0x23A1, 0xCD39), // Red Gen II Graphics V2.0
    GEN1("d7037c83e1ae5b39bde3c30787637ba1d4c48ce2", 0x23A1, 0xCD39), // Blue
    GEN1("87d523fe1a0c548db7c5477b451ddec1eb083c06", 0x23A1, 0xCD39), // Red DE
    GEN1("20e72dc6f41493eee1fdd0cef54214e6c3389688", 0x23A1, 0xCD39), // Blue DE
    GEN1("47a7622fa30e6402a3891fe65b3a930bf9bd7aec", 0x239D, 0xCD39), // Red FR
    GEN1("47faa910d0e073c600665bf9c83b6bd17babdf8a", 0x239D, 0xCD39), // Blue FR
    GEN1("65b97cf8f2f1cff711a6d08c6c894c8ce65ce522", 0x23A1, 0xCD39), // Red IT
    GEN1("f69ed1a1332f04c24c7db899a09019bb045fa8b3", 0x23A1, 0xCD39), // Blue IT
    GEN1("fc17c5b904d551b1b908054ccd1c493f755f832a", 0x23A0, 0xCD39), // Red ES
    GEN1("7715e7b133e8634df48918b9138374110212a108", 0x23A0, 0xCD39), // Blue ES
    GEN1("a2fcbaeaeac0ca6ef13776147aeedba301775028", 0x0E35, 0xCD39), // Green (LandaR's translation)
    GEN1("2e94d09c1e16a57eb079404c030f26fdeeac949d", 0x21D1, 0x0DAE), // PureRed v2.7.6
    GEN1("d419fe244fa17196f7df46ddab47c840e7573652", 0x21D1, 0x0DAE), // PureBlue v2.7.6
    GEN1("fe4c63a67c8b28770916cc7b1788f9eeb04ccf02", 0x21D1, 0x0DAE), // PureGreen v2.7.6
    CRYSTAL("f4cd194bdee0d04ca4eac29e09b8e4e9d818c133", 0x3B97, 0x28B2), // Crystal
    CRYSTAL("f2f52230b536214ef7c9924f483392993e226cfb", 0x3B97, 0x28B2), // Crystal rev 1
    CRYSTAL("a0fc810f1d4e124434f7be2c989ab5b5892ddf36", 0x3B97, 0x28B2), // Crystal (Australia)
    CRYSTAL("accb584293ba056152f1fd908439b019017ff2fe", 0x3B81, 0x289C), // Crystal DE
    CRYSTAL("c055992b16b7399c687647725cdd1f4f13a2f75c", 0x3B68, 0x2893), // Crystal FR
    CRYSTAL("6cee05e5b95beeae74b8365ad18ec4a07a8c4af8", 0x3B85, 0x2894), // Crystal IT
    CRYSTAL("889a06fc0bb863666865aa69def0adf97945ac2a", 0x3B65, 0x2890), // Crystal ES
    CRYSTAL("74a6727e4406c35bc2d4f81347a5c5fdb8970663", 0x3B62, 0x287B), // Crystal Legacy v1.3.1
    CRYSTAL("a1c4da6b0057c98fe4ebea45d6812a484fc69abd", 0x3CDC, 0x28C8), // Crystal Clear v2.5.11
    CRYSTAL("6fc677bf7a9db103cb9ee11ac08d26782e69ae41", 0x3CDC, 0x28C8), // ... Color Filter
    CRYSTAL("84d5c4924c3f1f3fc690669148b7e392948fb23d", 0x3CDC, 0x28C8), // Crystal Clear v2.6.0
    CRYSTAL("534876e4e4d0d79a82fef3bbe5bea11c40451727", 0x3CDC, 0x28C8), // ... Color Filter
    GOLD("d8b8a3600a465308c9953dfa04f0081c05bdcb94", 0x3D98, 0x29A3), // Gold
    GOLD("49b163f7e57702bc939d642a18f591de55d92dae", 0x3D98, 0x29A3), // Silver
    GOLD("9254195d461ea942eaaa08cc4b83de3cf82aea0d", 0x3D8F, 0x29D0), // Gold DE
    GOLD("8ecc58d621faaedf2a934bd2583d527220df7bb9", 0x3D8F, 0x29D0), // Silver DE
    GOLD("c147c0d8c2b71b7628a7233436f5c052b5b17081", 0x3D27, 0x29B5), // Gold FR
    GOLD("a4a7e8079b7a53e4d9ef43382bbb1090b9d45d1a", 0x3D27, 0x29B5), // Silver FR
    GOLD("032608fe8947b627584a4a0eccc7bf9ad3588426", 0x3D87, 0x29C8), // Gold IT
    GOLD("c9eca9d0a837beb9137bb7d779e469c54e9f8d77", 0x3D87, 0x29C8), // Silver IT
    GOLD("162ea54c6a3cff374642e6dd842f9bffac847e7b", 0x3D39, 0x29C7), // Gold ES
    GOLD("05bd978ab2cb104b0aff3f696896e30885203a18", 0x3D39, 0x29C7), // Silver ES
    POLISHED("e55859484c5cda70e05daed59b14662e0a0f8eac", 0x394F, 0x220A), // Polished Crystal 3.2.0
    POLISHED("79ebf9984eac8081f488d15a35a6c5d11b4f84e2", 0x394F, 0x220A), // 3.2.1
    POLISHED("beb8b38280af59e9ef84be12684a6ecf09021c9b", 0x3967, 0x220A), // 3.2.2
    POLISHED("6930b48af5844d373e3c9130f26d6dd1084cf4ed", 0x3967, 0x220A), // 3.2.3
    POLISHED("11d461629363402fc15b5005ef51b8f44e726140", 0x394F, 0x220A), // 3.2.0 debug
    POLISHED("9c13585eb34efdcd881c2e68f029b820bddf349d", 0x394F, 0x220A), // 3.2.1 debug
    POLISHED("bea9804dc88a4ee370af62ff3139fdf1380277bf", 0x3967, 0x220A), // 3.2.2 debug
    POLISHED("457d61dfc28a17388b87792595433ba20bd1c1ed", 0x3967, 0x220A), // 3.2.3 debug
    POLISHED("b012f6d55c34c972778f5566e1cc910962dd7ab5", 0x3941, 0x21FC), // 3.2.0 faithful
    POLISHED("666f8edfb9efd8c301adbc14d38ccfaae33a047d", 0x3941, 0x21FC), // 3.2.1 faithful
    POLISHED("e63b1e52a9f71c3948e3e7e515e9939d728fc679", 0x3959, 0x21FC), // 3.2.2 faithful
    POLISHED("3ff091a8e94a0c031372b6f0275e12620fe3d766", 0x3959, 0x21FC), // 3.2.3 faithful
    POLISHED("c0a2c70d73ce68830a891ddd292300c90766acdd", 0x3941, 0x21FC), // 3.2.0 faithful debug
    POLISHED("c4bd263e58325c6c04c34462c1b4a37fba085e9c", 0x3941, 0x21FC), // 3.2.1 faithful debug
    POLISHED("772858dd5a3e66dea4454d5f83b48c83d732ca69", 0x3959, 0x21FC), // 3.2.2 faithful debug
    POLISHED("b5393eb27fec51970cc9186f36c34e94494bfd39", 0x3959, 0x21FC), // 3.2.3 faithful debug
    POLISHED_V330("fd653cd1cef00c167c58b61b90bf8944ce02dfa1", 0x399F, 0x21D9), // 3.3.0
    POLISHED_V330("5784cacac6374bd09fbcc66ac62d6f4d39d00f15", 0x399F, 0x21D9), // 3.3.0 debug
    POLISHED_V330("0c79305c4c9f2ac7c1f7cd7ecdeaad0c58402d15", 0x3991, 0x21CB), // 3.3.0 faithful
    POLISHED_V330("d40c0ff58d2a3327cc0253fcd6c7f36365cfd9c7", 0x3991, 0x21CB), // 3.3.0 faithful debug
};

const struct pd_ffm_gb* pd_ffm_gb_tables(const char* sha1) {
    for (size_t i = 0; sha1 && i < sizeof GB_SONGS / sizeof *GB_SONGS; i++)
        if (!strcmp(GB_SONGS[i].sha1, sha1)) return &GB_SONGS[i];
    return NULL;
}

#define GBM_KEY(bank, id) (0x0F000000u | (uint32_t) (bank) << 8 | (uint32_t) (id))
#define GBM_STILL_FRAMES 90
#define GBM_MIN_PERIOD 120
#define GBM_BOOT_FRAMES 600 // ~10 s: past the logos (and Yellow's Pikachu) to the title screen
#define GBM_STATE 64

static int gb_stride(const struct pd_ffm_gb* t) { return t->kind == GBM_POLISHED ? 0x24 : 0x32; }
static uint16_t gb_flags(const struct pd_ffm_gb* t, int ch) {
    return (uint16_t) (t->channel1 + (t->kind == GBM_POLISHED ? 7 : 3) + gb_stride(t) * ch);
}

uint32_t pd_ffm_gb_key(const struct pd_ffm_gb* t, pd_ffm_read_fn read, void* ctx) {
    uint8_t b[4];
    if (!t) return 0;
    if (t->kind != GBM_GEN1) {
        // The first music channel that's on: its own MusicID (the struct's first word, before its flags byte).
        for (int ch = 0; ch < 4; ch++) {
            const uint16_t flags = gb_flags(t, ch);
            if (!read(ctx, flags, b, 1)) return 0;
            if (!(b[0] & 1)) continue;
            if (!read(ctx, (uint32_t) (flags - (t->kind == GBM_POLISHED ? 7 : 3)), b, 2)) return 0;
            const int id = b[0] | b[1] << 8;
            return id >= 1 && id <= 0xFF ? GBM_KEY(0, id) : 0;
        }
        return 0;
    }
    // Gen 1: the first of wChannelSoundIDs' music channels playing, from wAudioROMBank's bank.
    if (!read(ctx, 0xC026, b, 4)) return 0;
    for (int i = 0; i < 4; i++)
        if (b[i]) {
            uint8_t bank;
            return read(ctx, 0xC0EF, &bank, 1) ? GBM_KEY(bank, b[i]) : 0;
        }
    return 0;
}

/* The music channels' state Gen1LoopWatch compares: what plays next follows from it alone. */
static int gb_state(struct pd_ffm* f, uint8_t* out) {
    struct mCore* core = f->core;
    const struct pd_ffm_gb* t = f->gb;
    int n = 0;
    if (t->kind == GBM_GEN1) {
        static const uint16_t R[][2] = { { 0xC006, 8 }, { 0xC016, 8 }, { 0xC026, 4 }, { 0xC0B6, 4 }, { 0xC0BE, 4 } };
        for (size_t r = 0; r < sizeof R / sizeof *R; r++)
            for (int i = 0; i < R[r][1]; i++) out[n++] = (uint8_t) core->busRead8(core, (uint32_t) R[r][0] + (uint32_t) i);
        return n;
    }
    static const uint8_t CRYSTAL_R[][2] = { { 3, 1 }, { 6, 4 }, { 0x15, 1 }, { 0x18, 1 } };
    static const uint8_t POLISHED_R[][2] = { { 7, 1 }, { 3, 4 }, { 0x12, 1 }, { 0x14, 1 } };
    const uint8_t (*R)[2] = t->kind == GBM_POLISHED ? POLISHED_R : CRYSTAL_R;
    for (int ch = 0; ch < 4; ch++)
        for (int r = 0; r < 4; r++)
            for (int i = 0; i < R[r][1]; i++)
                out[n++] = (uint8_t) core->busRead8(core, (uint32_t) (t->channel1 + gb_stride(t) * ch + R[r][0] + i));
    return n;
}

/* pk_sound_renderer.c's pk_api_sound_park_gb: the main loop parked on a `jr @`, only VBlank keeps the sound engine going. */
static bool gb_park(struct pd_ffm* f) {
    struct mCore* core = f->core;
    struct GB* gb = (struct GB*) core->board;
    struct SM83Core* cpu = (struct SM83Core*) core->cpu;
    const uint16_t spin = f->gb->spin;
    for (int i = 0; i < 5000000; i++) {
        core->step(core);
        if (gb->memory.ime && (gb->memory.ie & 1) && (gb->memory.io[GB_REG_LCDC] & 0x80) && !cpu->halted && !cpu->irqPending) {
            if (spin >= 0xC000 && spin < 0xDFFF) { // Red / Blue: no `jr @` in bank 0, so one in WRAM
                core->busWrite8(core, spin, 0x18);
                core->busWrite8(core, (uint16_t) (spin + 1), 0xFE);
            }
            cpu->pc = spin;
            cpu->memory.setActiveRegion(cpu, cpu->pc);
            return true;
        }
    }
    return false;
}

/* pk_api_sound_call_gb: the game's [fn] with A = a, C = c (and DE = c) from the park, back at the park, interrupts held. */
static bool gb_call(struct pd_ffm* f, uint16_t fn, uint8_t a, uint8_t c) {
    struct mCore* core = f->core;
    struct GB* gb = (struct GB*) core->board;
    struct SM83Core* cpu = (struct SM83Core*) core->cpu;
    const uint16_t ret = f->gb->spin;
    bool ime = gb->memory.ime, pending = cpu->irqPending;
    gb->memory.ime = false;
    cpu->irqPending = false;
    cpu->sp -= 2;
    core->busWrite8(core, cpu->sp, (uint8_t) (ret & 0xFF));
    core->busWrite8(core, (uint16_t) (cpu->sp + 1), (uint8_t) (ret >> 8));
    cpu->a = a;
    cpu->c = c;
    cpu->d = 0;
    cpu->e = c;
    cpu->halted = false;
    cpu->pc = fn;
    cpu->memory.setActiveRegion(cpu, cpu->pc);
    bool ok = false;
    for (int i = 0; i < 2000000 && !ok; i++) {
        core->step(core);
        ok = cpu->pc == ret;
    }
    gb->memory.ime = ime;
    cpu->irqPending = pending;
    return ok;
}

static uint32_t gb_now(struct pd_ffm* f) { return pd_ffm_gb_key(f->gb, core_read, f->core); }

/* Gen1MusicRenderer.start: PlayMusic from the park (Crystal's engine silenced first by PlayMusic(0): its _PlayMusic leaves
 * the channels a song doesn't use playing the last one's), true once the channels play it. */
static bool gb_start(struct pd_ffm* f, uint32_t key) {
    const int bank = (int) (key >> 8 & 0xFF), id = (int) (key & 0xFF);
    const bool crystal = f->gb->kind != GBM_GEN1;
    if (crystal && !gb_call(f, f->gb->playMusic, 0, 0)) return false;
    if (!gb_call(f, f->gb->playMusic, (uint8_t) id, (uint8_t) (crystal ? id : bank))) return false;
    for (int i = 0; i < START_FRAMES; i++) {
        frame(f, NULL, 0);
        if (gb_now(f) == key) return true;
    }
    return false;
}

/* Gen1MusicRenderer.record with Gen1LoopWatch: the first frame the channels' state repeats an earlier one's (at least 2 s
 * apart) is where the song came round; a state that stops changing is a song that ended (a fanfare). */
static int record_gb(struct pd_ffm* f, uint32_t key) {
    uint8_t* states = malloc((size_t) (WATCHDOG_FRAMES + 1) * GBM_STATE);
    if (!states) return REC_FAILED;
    int result = REC_FAILED;
    for (int attempt = 0; attempt < ATTEMPTS && result == REC_FAILED; attempt++) {
        if (!gb_start(f, key)) {
            result = REC_ENDED;
            break;
        }
        if (clip_there(f, key)) {
            result = REC_CACHED;
            break;
        }
        size_t pos = 0, stopAt = f->bufFrames;
        int frames = 0, seen = 0, still = 0, start = -1, end = -1, len = 0;
        int* first = malloc(sizeof(int) * (WATCHDOG_FRAMES + 1)); // each kept state's frame
        if (!first) break;
        bool spoiled = false, ended = false;
        uint8_t now[GBM_STATE], last[GBM_STATE];
        while (pos < stopAt && frames < WATCHDOG_FRAMES && !f->stop) {
            f->frameStart[frames++] = (int) pos;
            pos += (size_t) frame(f, f->buf + pos * 2, f->bufFrames - pos);
            uint32_t k = gb_now(f);
            if (k != key) {
                ended = !k;
                spoiled = true;
                break;
            }
            if (end >= 0) continue;
            const int fr = frames - 1;
            const int n = gb_state(f, now);
            still = fr > 0 && n == len && !memcmp(now, last, (size_t) n) ? still + 1 : 0;
            memcpy(last, now, (size_t) n);
            len = n;
            if (still >= GBM_STILL_FRAMES) {
                ended = spoiled = true;
                break;
            }
            int j = 0;
            while (j < seen && memcmp(states + (size_t) j * GBM_STATE, now, (size_t) n)) j++;
            if (j == seen) {
                memcpy(states + (size_t) seen * GBM_STATE, now, (size_t) n);
                first[seen++] = fr;
            } else if (fr - first[j] >= GBM_MIN_PERIOD) {
                start = first[j] + 1;
                end = fr + 1;
                size_t tail = pos + (size_t) f->rate * LOOP_TAIL_SECONDS;
                stopAt = tail < f->bufFrames ? tail : f->bufFrames;
            }
        }
        f->frameStart[frames] = (int) pos;
        free(first);
        if (f->stop) {
            result = REC_STOPPED;
            break;
        }
        if (ended) {
            result = REC_ENDED;
            break;
        }
        if (spoiled) continue;
        int from, n;
        if (end >= 0 && end <= frames &&
            loop_splice(f->buf, (int) pos, f->frameStart[start], f->frameStart[end], f->rate, &from, &n)) {
            result = write_clip(f, key, f->buf, from, f->buf + (size_t) from * 2, n) ? REC_CACHED : REC_FAILED;
            if (result == REC_CACHED)
                fprintf(stderr, "FF music: recorded song %02x:%02x as song_%07x, a %.1f s loop\n", (unsigned) (key >> 8 & 0xFF),
                        (unsigned) (key & 0xFF), (unsigned) key, (double) n / f->rate);
            break;
        }
        if (pos >= f->bufFrames) {
            result = write_clip(f, key, f->buf, 0, f->buf, (int) pos) ? REC_CACHED : REC_FAILED;
            break;
        }
    }
    free(states);
    return result;
}

/* FfMusicRenderer.record: the song alone from its first note until its loop is seen (or CAPTURE_SECONDS), cut. */
static int record(struct pd_ffm* f, int id) {
    for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
        if (!force_song(f, id)) return REC_ENDED;
        uint32_t key = 0;
        for (int i = 0; i < START_FRAMES && !key; i++) {
            frame(f, NULL, 0);
            key = core_key(f->core);
        }
        if (!key) return REC_ENDED;
        if (clip_there(f, key)) return REC_CACHED;
        struct loopwatch w = { NULL, 0, -1, -1, -1, -1 };
        uint32_t* history = malloc(sizeof(uint32_t) * (WATCHDOG_FRAMES + 1));
        if (!history) return REC_FAILED;
        w.history = history;
        size_t pos = 0, stopAt = f->bufFrames;
        int frames = 0;
        bool spoiled = false, ended = false;
        while (pos < stopAt && frames < WATCHDOG_FRAMES && !f->stop) {
            f->frameStart[frames++] = (int) pos;
            pos += (size_t) frame(f, f->buf + pos * 2, f->bufFrames - pos);
            uint32_t now = core_key(f->core);
            if (now != key) {
                ended = !now;
                spoiled = true;
                break;
            }
            watch_frame(f, &w);
            if (w.end >= 0 && stopAt == f->bufFrames) {
                size_t tail = pos + (size_t) f->rate * LOOP_TAIL_SECONDS;
                stopAt = tail < f->bufFrames ? tail : f->bufFrames;
            }
        }
        free(history);
        if (f->stop) return REC_STOPPED;
        if (ended) return REC_ENDED;
        if (spoiled) continue;
        if (w.end >= 0) {
            int from, len;
            if (loop_splice(f->buf, (int) pos, f->frameStart[w.start], f->frameStart[w.end], f->rate, &from, &len)) {
                if (!write_clip(f, key, f->buf, from, f->buf + (size_t) from * 2, len)) return REC_FAILED;
                fprintf(stderr, "FF music: recorded song %d as song_%07x, a %.1f s loop\n", id & 0xFFFF, (unsigned) key,
                        (double) len / f->rate);
                return REC_CACHED;
            }
        }
        if (pos >= f->bufFrames) { // no loop seen: kept whole, looped from its top
            if (!write_clip(f, key, f->buf, 0, f->buf, (int) pos)) return REC_FAILED;
            fprintf(stderr, "FF music: recorded song %d as song_%07x, no loop seen\n", id & 0xFFFF, (unsigned) key);
            return REC_CACHED;
        }
    }
    return REC_FAILED;
}

static void run(struct pd_ffm* f) {
    if (!session_open(f)) {
        fprintf(stderr, "FF music: the render session didn't start\n");
        return;
    }
    // Boot past the logos (the sound engine set up), then wait for the game's own music, then park. A Game Boy game:
    // to its title screen, then its main loop parks.
    if (f->gb) {
        for (int i = 0; i < GBM_BOOT_FRAMES && !f->stop; i++) frame(f, NULL, 0);
        if (!gb_park(f)) fprintf(stderr, "FF music: couldn't park the render session\n");
    } else {
        for (int i = 0; i < BOOT_FRAMES && !f->stop; i++) frame(f, NULL, 0);
        for (int i = BOOT_FRAMES; i < MAX_BOOT_FRAMES && !f->stop && !core_key(f->core); i++) frame(f, NULL, 0);
        if (!park(f)) fprintf(stderr, "FF music: couldn't park the render session\n");
    }
    while (!f->stop) {
        uint32_t key = 0;
        bool got = false;
        lock_on(&f->lock);
        if (f->queued) {
            key = f->queue[0];
            memmove(f->queue, f->queue + 1, sizeof(uint32_t) * (size_t) --f->queued);
            got = true;
        }
        lock_off(&f->lock);
        if (!got) {
            nap(20);
            continue;
        }
        if (clip_there(f, key)) continue;
        if (f->gb) {
            int r = record_gb(f, key);
            if (r == REC_ENDED || r == REC_FAILED) {
                fprintf(stderr, "FF music: song %02x:%02x %s - played sped up\n", (unsigned) (key >> 8 & 0xFF), (unsigned) (key & 0xFF),
                        r == REC_ENDED ? "ends by itself or didn't start" : "kept getting interrupted");
                never(f, key);
            }
            continue;
        }
        int id = song_id(&f->songs, key);
        int r = id < 0 ? REC_ENDED : record(f, id);
        if (r == REC_ENDED || r == REC_FAILED) {
            if (id >= 0)
                fprintf(stderr, "FF music: song %d %s - played sped up\n", id & 0xFFFF,
                        r == REC_ENDED ? "ends by itself or didn't start" : "kept getting interrupted");
            never(f, key);
        }
    }
    session_close(f);
}

#ifdef _WIN32
static DWORD WINAPI thread_main(LPVOID p) {
    run(p);
    return 0;
}
#else
static void* thread_main(void* p) {
    run(p);
    return NULL;
}
#endif

static void make_dirs(const char* dir) {
    char p[900];
    snprintf(p, sizeof p, "%s", dir);
    for (char* s = p + 1; *s; s++)
        if (*s == '/' || *s == '\\') {
            char c = *s;
            *s = 0;
            make_dir(p);
            *s = c;
        }
    make_dir(p);
}

static struct pd_ffm* open_session(const void* rom, size_t size, int rate, const char* dir, const struct pd_ffm_gb* gb);

struct pd_ffm* pd_ffm_open(const void* rom, size_t size, int rate, const char* dir) {
    return open_session(rom, size, rate, dir, NULL);
}

struct pd_ffm* pd_ffm_open_gb(const void* rom, size_t size, int rate, const char* dir, const struct pd_ffm_gb* gb) {
    return gb ? open_session(rom, size, rate, dir, gb) : NULL;
}

/* The recorder beside the armGBA core runs with no frontend's logger (this library's retro_init never ran), and mGBA then
 * prints every BIOS call and DMA of every song to the app's log: nobody reads a recording's. */
static void quiet_log(struct mLogger* log, int category, enum mLogLevel level, const char* format, va_list args) {
    (void) log, (void) category, (void) level, (void) format, (void) args;
}
static struct mLogger quietLogger = {.log = quiet_log};

static struct pd_ffm* open_session(const void* rom, size_t size, int rate, const char* dir, const struct pd_ffm_gb* gb) {
    if (!mLogGetContext()) mLogSetDefaultLogger(&quietLogger);
    if (!rom || size < 0x200 || size > (64u << 20) || rate < 8000 || !dir || !*dir) return NULL;
    struct pd_ffm* f = calloc(1, sizeof *f);
    if (!f) return NULL;
    f->rom = malloc(size);
    if (!f->rom) {
        free(f);
        return NULL;
    }
    memcpy(f->rom, rom, size);
    f->size = size;
    f->rate = rate;
    snprintf(f->dir, sizeof f->dir, "%s", dir);
    f->gb = gb;
    if (!gb && !locate(f->rom, size, &f->songs)) {
        free(f->songs.list);
        free(f->rom);
        free(f);
        return NULL;
    }
    f->bufFrames = (size_t) rate * CAPTURE_SECONDS;
    f->buf = malloc(f->bufFrames * 4);
    f->frameStart = malloc(sizeof(int) * (WATCHDOG_FRAMES + 1));
    if (!f->buf || !f->frameStart) {
        free(f->buf);
        free(f->frameStart);
        free(f->songs.list);
        free(f->rom);
        free(f);
        return NULL;
    }
    make_dirs(dir);
    lock_init(&f->lock);
#ifdef _WIN32
    f->thread = CreateThread(NULL, 0, thread_main, f, 0, NULL);
    bool started = f->thread != NULL;
#else
    bool started = !pthread_create(&f->thread, NULL, thread_main, f);
#endif
    if (!started) {
        lock_free(&f->lock);
        free(f->buf);
        free(f->frameStart);
        free(f->songs.list);
        free(f->rom);
        free(f);
        return NULL;
    }
    return f;
}

void pd_ffm_close(struct pd_ffm* f) {
    if (!f) return;
    f->stop = 1;
#ifdef _WIN32
    WaitForSingleObject(f->thread, INFINITE);
    CloseHandle(f->thread);
#else
    pthread_join(f->thread, NULL);
#endif
    lock_free(&f->lock);
    free(f->buf);
    free(f->frameStart);
    free(f->songs.list);
    free(f->rom);
    free(f);
}

void pd_ffm_request(struct pd_ffm* f, uint32_t header) {
    if (!f || !header) return;
    lock_on(&f->lock);
    // Out of its old place (if asked before), the oldest ask dropped when full, then first in line: the song heard now.
    int n = 0;
    for (int i = 0; i < f->queued; i++)
        if (f->queue[i] != header) f->queue[n++] = f->queue[i];
    if (n == QUEUE) n--;
    memmove(f->queue + 1, f->queue, sizeof(uint32_t) * (size_t) n);
    f->queue[0] = header;
    f->queued = n + 1;
    lock_off(&f->lock);
}

uint32_t pd_ffm_header_of(struct pd_ffm* f, int id) {
    for (int i = 0; f && i < f->songs.count; i++)
        if (f->songs.list[i].id == id) return f->songs.list[i].header;
    return 0;
}

int pd_ffm_state(struct pd_ffm* f, uint32_t header) {
    if (!f || !header) return -1;
    if (clip_there(f, header)) return 1;
    int r = 0;
    lock_on(&f->lock);
    for (int i = 0; i < f->nevers; i++)
        if (f->never[i] == header) r = -1;
    lock_off(&f->lock);
    if (!r && (f->gb ? (header >> 24) != 0x0F : song_id(&f->songs, header) < 0)) r = -1;
    return r;
}
