// PokeDaisy — the player's game on mGBA, behind pk_api.h: start and close it, run its frames, its picture, sound and
// keys, and read its memory. No JNI here: Android calls it through pokedaisy_jni.c, the iPad app straight.
// GPL-3.0 (see NOTICE).

#include <stdlib.h>
#include <string.h>
#include <stdio.h>
#include <stdarg.h>
#include <time.h>

#include <mgba/core/core.h>
#include <mgba/core/log.h>
#include <mgba/core/config.h>
#include <mgba/core/blip_buf.h>
#include <mgba-util/vfs.h>
#include <mgba/internal/gba/gba.h>
#include <mgba/internal/gb/gb.h>

#include "pk_call.h"
#include "pk_cheats.h"
#include "pk_coop.h"
#include "pk_coop_lock.h"
#include "pk_core_access.h"
#include "pk_flight.h"
#include "pk_host.h"
#include "pk_ra_memory.h"
#include "pk_gb_field.h"
#include "pk_gb_follow.h"
#include "pk_perf.h"
#include "pk_rewind.h"
#include "pk_savevf.h"
#include "pk_text.h"
#include "pk_wide.h"
#ifdef PK_NDS_ENABLED
#include "nds/pk_nds.h"
#include "nds/pk_nds_field.h"
#endif
#include "pk_session.h"   // last: its `g` (the game's state) is a macro

#ifdef __ANDROID__
#include <android/log.h>
#include <sys/system_properties.h>
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  "pokedaisy/jni", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "pokedaisy/jni", __VA_ARGS__)
#define PK_LOG_MGBA(category, line) __android_log_print(ANDROID_LOG_ERROR, "pokedaisy/mgba", "%s: %s", category, line)
#else
#define LOGI(...) (fprintf(stderr, "pokedaisy: " __VA_ARGS__), fputc('\n', stderr))
#define LOGE(...) LOGI(__VA_ARGS__)
#define PK_LOG_MGBA(category, line) fprintf(stderr, "pokedaisy/mgba: %s: %s\n", category, line)
#endif

_Static_assert(sizeof(color_t) == 4, "pk_api_video's pixels are 4 bytes");
_Static_assert(PK_API_FIELD_KNOWN == PK_FIELD_KNOWN, "field bit KNOWN");
_Static_assert(PK_API_FIELD_LOCKED == PK_FIELD_LOCKED, "field bit LOCKED");
_Static_assert(PK_API_FIELD_BATTLE == PK_FIELD_BATTLE, "field bit BATTLE");
_Static_assert(PK_API_FIELD_TEXT == PK_FIELD_TEXT, "field bit TEXT");
_Static_assert(PK_API_FIELD_BIKE == PK_FIELD_BIKE, "field bit BIKE");
_Static_assert(PK_API_FIELD_SURF == PK_FIELD_SURF, "field bit SURF");
_Static_assert(PK_API_FIELD_AVATAR == PK_FIELD_AVATAR, "field bit AVATAR");
_Static_assert(PK_API_FIELD_WILD_HELD == PK_FIELD_WILD_HELD, "field bit WILD_HELD");
_Static_assert(PK_API_FIELD_WINDOW == PK_FIELD_WINDOW, "field bit WINDOW");

_Static_assert(PK_API_WIDE_SCENE_FIELD == PK_WIDE_SCENE_FIELD, "wide scene FIELD");
_Static_assert(PK_API_WIDE_SCENE_TEXT == PK_WIDE_SCENE_TEXT, "wide scene TEXT");
_Static_assert(PK_API_WIDE_SCENE_OVERLAY == PK_WIDE_SCENE_OVERLAY, "wide scene OVERLAY");
_Static_assert(PK_API_WIDE_SCENE_BATTLE_START == PK_WIDE_SCENE_BATTLE_START, "wide scene BATTLE_START");
_Static_assert(PK_API_WIDE_SCENE_OFF == PK_WIDE_SCENE_OFF, "wide scene OFF");
_Static_assert(PK_API_WIDE_SCENE_FADE == PK_WIDE_SCENE_FADE, "wide scene FADE");
_Static_assert(PK_API_WIDE_SCENE_MENU == PK_WIDE_SCENE_MENU, "wide scene MENU");
_Static_assert(PK_API_WIDE_MAX_WIDTH == PK_WIDE_MAX_VIEW_W && PK_API_WIDE_MAX_HEIGHT == PK_WIDE_MAX_VIEW_H, "wide window bounds");

struct pk_session pk_session;
pthread_rwlock_t pk_coreLock = PTHREAD_RWLOCK_INITIALIZER;
#ifdef PK_NDS_ENABLED
// Serializes mutable DS RAM / DTCM accesses (pk_api_read, pk_api_ra_read_memory) against DS emulation frames
// (pk_api_run_frame, pk_api_finish_save, pk_api_write). Lock ordering: always pk_coreLock before pk_ndsMemLock.
static pthread_mutex_t pk_ndsMemLock = PTHREAD_MUTEX_INITIALIZER;
#define PK_NDS_ROM_WINDOW 0x08000000u
static void pkNdsMemLock(void) { pthread_mutex_lock(&pk_ndsMemLock); }
static void pkNdsMemUnlock(void) { pthread_mutex_unlock(&pk_ndsMemLock); }
#endif

#define PK_REWIND_INTERVAL 2

// mGBA's log, for every core in the process (the player's, STEADY's render core, LINK PLAY's). With no logger mGBA
// printf()s each message, and a game reading unmapped memory logs every byte: a hack's BIOS LZ77 copy from a bad
// address held one frame for seconds, and RESTART GAME's wait for the emu thread became an ANR (Crashlytics, 1.4.0).
// Only errors are logged, at most a few a second; game errors, stubs and the rest are dropped unformatted.
static void pk_mgba_log(struct mLogger* logger, int category, enum mLogLevel level, const char* format, va_list args) {
    (void) logger;
    if (!(level & (mLOG_FATAL | mLOG_ERROR))) return;
    static pthread_mutex_t logLock = PTHREAD_MUTEX_INITIALIZER;
    static time_t windowSecond;
    static int inWindow;
    if (pthread_mutex_trylock(&logLock) != 0) return;
    struct timespec now;
    clock_gettime(CLOCK_MONOTONIC, &now);
    if (now.tv_sec != windowSecond) {
        windowSecond = now.tv_sec;
        inWindow = 0;
    }
    bool allowed = inWindow < 5;
    if (allowed) ++inWindow;
    pthread_mutex_unlock(&logLock);
    if (!allowed) return;
    char line[256];
    vsnprintf(line, sizeof(line), format, args);
    PK_LOG_MGBA(mLogCategoryName(category), line);
}

static struct mLogger pk_mgbaLogger = { .log = pk_mgba_log, .filter = NULL };

__attribute__((constructor)) static void pk_install_mgba_logger(void) {
    mLogSetDefaultLogger(&pk_mgbaLogger);
}

// mGBA's mLog asks mCoreThreadLogger for the calling thread's mCoreThread first, on every message - every SWI and DMA
// logs one at DEBUG - and that goes through pthread_once. Nothing here runs an mCoreThread, so the answer is always
// NULL; Android's build links log.c's call here instead (pk_api.cmake: -Wl,--wrap=mCoreThreadLogger). From 1.6.2 the emu
// thread was found stuck for good in that pthread_once (Crashlytics: the ANRs in EmulatorEngine.start, the frozen game
// players restarted): bionic's pthread_once waits forever once its word holds anything but "not started" / "done".
struct mLogger* __wrap_mCoreThreadLogger(void);
struct mLogger* __wrap_mCoreThreadLogger(void) {
    return NULL;
}

// Game Boy / Color ROMs run on mGBA's GB core too (M_CORE_GB). Red/Blue/Yellow
// are SGB-enhanced, so the core would frame them in a 256x224 Super Game Boy
// border: turn borders off, which keeps every GB game at its 160x144 screen. And half volume (below).
void pk_gb_config(struct mCore* core) {
    if (core->platform(core) != mPLATFORM_GB) {
        return;
    }
    // Option by option: mCoreLoadForeignConfig maps the whole config, and with
    // no "volume" key in it the GB core's master volume went to 0 (Yellow was silent).
    mCoreConfigSetIntValue(&core->config, "sgb.borders", 0);
    core->reloadConfigOption(core, "sgb.borders", &core->config);
    // Half of mGBA's full volume: at 0x100 its GB mixer scales the channels by 12 into an int16, which four loud
    // channels overflow - Crystal and Yellow wrapped and clipped in every loud passage (the "crushed" sound players
    // reported). Recorded headless at both volumes (mgba_dump's `volume` + `wav`): at 0x80 the loudest peak is ~28,700
    // of 32,767 and the music is about as loud as FireRed's.
    mCoreConfigSetIntValue(&core->config, "volume", PK_GB_VOLUME);
    core->reloadConfigOption(core, "volume", &core->config);
}

int pk_is_gba(const struct mCore* core) {
    return core && core->platform(core) == mPLATFORM_GBA;
}

static void pkDrainAudio(void) {
    if (g.gbAudio.left) {
        g.audioAvail = pk_gb_audio_read(&g.gbAudio, g.audio, PK_AUDIO_SCRATCH_SAMPLES) * 2;
        return;
    }
    struct blip_t* left = g.core->getAudioChannel(g.core, 0);
    struct blip_t* right = g.core->getAudioChannel(g.core, 1);
    int avail = blip_samples_avail(left);
    if (avail > PK_AUDIO_SCRATCH_SAMPLES) {
        avail = PK_AUDIO_SCRATCH_SAMPLES;
    }
    if (avail > 0) {
        blip_read_samples(left, g.audio, avail, 1);
        blip_read_samples(right, g.audio + 1, avail, 1);
        g.audioAvail = avail * 2;
    } else {
        g.audioAvail = 0;
    }
}

void pkRewindOff(void) {
    if (g.rewindEntries > 0) {
        pk_rewind_deinit(&g.rewind);
        memset(&g.rewind, 0, sizeof(g.rewind));
    }
    g.rewindEntries = 0;
    g.rewindTick = 0;
    g.rewinding = false;
}

static void pkRewindConfigure(int entries, bool reset) {
    if (entries < 0) entries = 0;
    if (!reset && entries == g.rewindEntries) return;
    pkRewindOff();
    if (entries > 0 && g.core) {
        pk_rewind_init(&g.rewind, (size_t) entries);
        g.rewindEntries = entries;
    }
}

void pk_api_set_rewind(int entries) {
    pkRewindConfigure(entries, false);
}

void pkRewindReset(void) {
    pkRewindConfigure(g.rewindEntries, true);
}

void pk_api_set_rewinding(bool on) {
    g.rewinding = on && g.rewindEntries > 0;
}

void pk_api_deinit(void) {
    pthread_rwlock_wrlock(&pk_coreLock);
#ifdef PK_NDS_ENABLED
    pk_nds_set_mem_lock(NULL, NULL);
    pk_nds_deinit();
#endif
    pkRewindOff();
    if (g.core) {
        pk_coop_uninstall(g.core);      // co-op's patches / block / RAM first (while the core is still up)
        pk_coop_lock_uninstall(g.core);  // coop-lock (plan 5 Task 5)
        pk_cheats_clear(g.core);        // and forgets the ROM bytes it kept
        pk_cheats_unpatch(g.core);      // the game options' (REUSABLE TMS) too
        pk_cheats_unblock(g.core);      // and PLAYER LOOK's blocks
        pk_gb_audio_detach(&g.gbAudio, g.core);
        g.core->deinit(g.core);         // unloads ROM, flushes and closes the save VFile
        g.core = NULL;
        // Both cores close the save VFile they were given themselves (GBUnloadROM: sramRealVf;
        // GBAUnloadROM: savedata.realVf), so closing it again here was a double close. With a
        // bare VFileFD the GBA's second close usually just failed (close() on a dead fd, EBADF,
        // and no free); a reused fd made it fdsan's abort in _vfdClose (1.2.1's Game Boy games).
        // pk_save_vf's close frees whatever happens, so in 1.3.1 a GBA game's close was a double
        // free: SIGABRT in pkSvClose (Crashlytics, 1.3.1 on the Thor).
        g.saveVf = NULL;
    }
    if (g.romFileVf) {
        if (g.romFile) g.romFileVf->unmap(g.romFileVf, (void*) g.romFile, g.romFileSize);
        g.romFileVf->close(g.romFileVf);
    }
    g.romFileVf = NULL;
    g.romFile = NULL;
    g.romFileSize = 0;
    pk_coop_reset();                // never a stale "installed" for the next game
    pk_coop_lock_reset();           // coop-lock (plan 5 Task 5)
    g.saveReadOnly = false;
    pk_text_close(g.text);
    g.text = NULL;
    g.textTried = false;
    free(g.video);
    g.video = NULL;
    g.vw = g.vh = 0;
    g.audioAvail = 0;
    pk_wide_configure(0);
    pk_field_configure(0);
    pk_wide_extras_reset();   // FOLLOWER and DAY AND NIGHT: the closed game's lead walked on in the next one
    pk_flight_configure(NULL, 0);   // FREE FLIGHT: the next game configures its own
    g.wideCrc = 0;
    g.wideW = 0;
    g.wideSkipNext = false;
    g.wideProbed = false;
    g.wideOut = NULL;
    g.wideOutCap = 0;
    g.wideUsedOut = false;
    pk_wide_drop_cached_out();
    free(g.wide);
    g.wide = NULL;
    pthread_rwlock_unlock(&pk_coreLock);
}

// The speed settings below (pk_perf.h, EXPAND's margin cache) on, unless `adb shell setprop debug.pokedaisy.perf 0` says
// otherwise for the next game started: how they were timed against the app without them, one install for both.
static bool pkPerfOn(void) {
#ifdef __ANDROID__
    char v[PROP_VALUE_MAX] = "";
    if (__system_property_get("debug.pokedaisy.perf", v) > 0 && v[0] == '0') return false;
#endif
    return true;
}

// Internal access for the Android co-op bridge and native tests.
struct mCore* pkMainCore(void) {
    return g.core;
}

bool pk_api_init(const char* romPath, const char* savePath) {
    if (g.core
#ifdef PK_NDS_ENABLED
        || pk_nds_active()
#endif
    ) {
        pk_api_deinit();
    }
    if (!romPath || !*romPath) {
        LOGE("cannot open ROM");
        return false;
    }

#ifdef PK_NDS_ENABLED
    if (pk_nds_is_rom(romPath)) {
        pthread_rwlock_wrlock(&pk_coreLock);
        bool ok = pk_nds_init(romPath, savePath, PK_SAMPLE_RATE);
        if (ok) {
            pk_nds_set_mem_lock(pkNdsMemLock, pkNdsMemUnlock);
            g.wide = calloc((size_t) PK_WIDE_MAX_VIEW_W * PK_WIDE_MAX_VIEW_H, sizeof(uint32_t));
            g.audioAvail = 0;
            g.wideSkipNext = false;
            g.wideW = g.wideH = 0;
            g.wideCrc = 0;
            g.wideSkipped = false;
        }
        pthread_rwlock_unlock(&pk_coreLock);
        return ok;
    }
#endif

    struct VFile* rom = VFileOpen(romPath, O_RDONLY);
    struct VFile* romFileVf = rom ? VFileOpen(romPath, O_RDONLY) : NULL;   // pk_read_rom_file's own handle
    if (!rom) {
        LOGE("cannot open ROM");
        return false;
    }

    struct mCore* core = mCoreFindVF(rom);
    if (!core) {
        LOGE("mCoreFindVF: unrecognized ROM");
        rom->close(rom);
        if (romFileVf) romFileVf->close(romFileVf);
        return false;
    }
    if (!core->init(core)) {
        LOGE("core->init failed");
        rom->close(rom);
        if (romFileVf) romFileVf->close(romFileVf);
        core->deinit(core);
        return false;
    }
    mCoreInitConfig(core, NULL);
    pk_gb_config(core);

    unsigned w, h;
    core->desiredVideoDimensions(core, &w, &h);
    color_t* video = calloc((size_t) w * h, sizeof(color_t));
    core->setVideoBuffer(core, video, w);

    // A quarter-speed host requests 192 kHz: about 3,215 samples per game frame. Keep enough room before
    // pkDrainAudio runs at the frame boundary (the old 2,048-sample buffer overflowed in slow motion).
    core->setAudioBufferSize(core, PK_AUDIO_SCRATCH_SAMPLES);
    blip_set_rates(core->getAudioChannel(core, 0), core->frequency(core), PK_SAMPLE_RATE);
    blip_set_rates(core->getAudioChannel(core, 1), core->frequency(core), PK_SAMPLE_RATE);

    if (!core->loadROM(core, rom)) {
        LOGE("core->loadROM failed");
        rom->close(rom);
        if (romFileVf) romFileVf->close(romFileVf);
        core->deinit(core);
        free(video);
        return false;
    }

    struct VFile* saveVf = NULL;
    g.saveReadOnly = false;
    int64_t saveSize = -1;
    if (savePath) {
        // O_CREAT so a fresh game starts with an empty SRAM file we own; fall
        // back to read-only if the file exists but isn't writable (e.g. an
        // adb-pushed import) so its save data still loads.
        saveVf = VFileOpen(savePath, O_RDWR | O_CREAT);
        if (!saveVf) {
            saveVf = VFileOpen(savePath, O_RDONLY);
            g.saveReadOnly = true; // no file at all (a folder it can't make one in) keeps nothing either
            if (saveVf) {
                LOGI("save opened read-only (new saves won't persist): %s", savePath);
            }
        }
        // A map the file can't give (read-only, or a file system without shared mappings) becomes a copy in memory:
        // mGBA never checks its map, and a NULL one crashed the first flash read (pk_savevf.c).
        saveVf = pk_save_vf(saveVf);
        if (saveVf) saveSize = saveVf->size(saveVf);   // as it came: mGBA grows a short one
        if (saveVf) {
            core->loadSave(core, saveVf);
        } else {
            LOGE("cannot open save path (continuing without persistent SRAM)");
        }
    }

    core->reset(core);
    bool perf = pkPerfOn();
    pk_idle_detect(core, perf);   // the game's wait for VBlank skipped, not run (pk_perf.h)
    pk_heal_rtc(core);
    if (pk_gb_clock_import(core, savePath, saveSize)) LOGI("clock taken from the save's .rtc file");
    pk_rest_reset();   // a new game: its own main loop depth
    pk_crash_reset();
#ifdef PK_WIDE_CACHE
    // EXPAND's margins kept between frames, only what changed drawn: the same pixels as drawing them all (mode 2: every
    // animated cell redrawn at once), about 0.6 ms less a frame on an A510 core (pk_wide_cache).
    pk_wide_cache(perf ? 2 : 0);
#endif
    if (!perf) LOGI("speed settings off (debug.pokedaisy.perf 0)");

    const uint8_t* romFile = NULL;
    size_t romFileSize = 0;
    if (romFileVf && pk_is_gba(core)) {
        ssize_t size = romFileVf->size(romFileVf);
        romFileSize = size > 0 ? ((size_t) size < SIZE_CART0 ? (size_t) size : SIZE_CART0) : 0;
        romFile = romFileSize ? romFileVf->map(romFileVf, romFileSize, MAP_READ) : NULL;
    }
    if (!romFile && romFileVf) {
        romFileVf->close(romFileVf);
        romFileVf = NULL;
        romFileSize = 0;
    }

    pthread_rwlock_wrlock(&pk_coreLock);
    g.core = core;
    pk_gb_follow_forget();   // FOLLOWER checks the new cart on its first frame
    g.romFileVf = romFileVf;
    g.romFile = romFile;
    g.romFileSize = romFileSize;
    g.video = video;
    g.vw = w;
    g.vh = h;
    g.saveVf = saveVf;
    g.audioAvail = 0;
    g.wideSkipNext = false;   // a game left in fast-forward mustn't keep the next one's EXPAND undrawn
    pk_gb_audio_attach(&g.gbAudio, core, PK_SAMPLE_RATE);
    // EXPAND's window: the GBA's, and a Game Boy game's (pk_wide_gb.c: Yellow so far).
    g.wide = calloc((size_t) PK_WIDE_MAX_VIEW_W * PK_WIDE_MAX_VIEW_H, sizeof(uint32_t));
    pthread_rwlock_unlock(&pk_coreLock);

    LOGI("core up: %ux%u, freq %d Hz, sample rate %d", w, h, core->frequency(core), PK_SAMPLE_RATE);
    return true;
}

int pk_api_platform(void) {
    pthread_rwlock_rdlock(&pk_coreLock);
    int platform = PK_API_PLATFORM_NONE;
#ifdef PK_NDS_ENABLED
    if (pk_nds_active()) {
        platform = PK_API_PLATFORM_NDS;
    } else
#endif
    if (g.core) {
        platform = pk_is_gba(g.core) ? PK_API_PLATFORM_GBA : PK_API_PLATFORM_GB;
    }
    pthread_rwlock_unlock(&pk_coreLock);
    return platform;
}

const void* pk_api_video(void) {
#ifdef PK_NDS_ENABLED
    if (pk_nds_active()) {
        return pk_nds_top();
    }
#endif
    return g.video;
}

int pk_api_video_width(void) {
#ifdef PK_NDS_ENABLED
    if (pk_nds_active()) {
        return PK_NDS_W;
    }
#endif
    return (int) g.vw;
}

int pk_api_video_height(void) {
#ifdef PK_NDS_ENABLED
    if (pk_nds_active()) {
        return PK_NDS_H;
    }
#endif
    return (int) g.vh;
}

// GAME FONT over every text on the picture (pk_text.c). From the running ROM, so TEXT LOOK's font is found as well.
int pk_api_text_open(void) {
    if (!g.core || !pk_is_gba(g.core) || g.vw != 240 || g.vh != 160) return 0;
    if (!g.textTried) {
        const struct GBA* gba = g.core->board;
        g.textTried = true;
        if (gba->memory.rom) g.text = pk_text_open((const uint8_t*) gba->memory.rom, gba->memory.romSize);
    }
    return pk_text_fonts(g.text);
}

void pk_api_text_changed(void) {
    pk_text_close(g.text);
    g.text = NULL;
    g.textTried = false;
}

int pk_api_text_scan(const uint8_t* letters, const int* skip, pk_text_run* out, int max) {
    if (!pk_api_text_open()) return 0;
    pk_text_letters(g.text, letters);
    return pk_text_scan(g.text, (const uint32_t*) g.video, (int) g.vw, skip, out, max);
}

void pk_api_text_erase(uint32_t* px, int w, int h, int dx, int dy) {
    if (g.text) pk_text_erase(g.text, (const uint32_t*) g.video, (int) g.vw, px, w, w, h, dx, dy);
}

void pk_api_gb_effects_only(uint16_t flags, uint16_t stride, uint8_t mask, uint16_t alarm) {
    const struct pk_gb_effects effects = { .flags = flags, .stride = stride, .alarm = alarm, .mask = mask };
    pk_gb_audio_effects_only(&g.gbAudio, &effects);
}

void pk_api_set_audio_rate(double rate) {
#ifdef PK_NDS_ENABLED
    if (pk_nds_active()) {
        pk_nds_set_audio_rate(rate);
        return;
    }
#endif
    if (g.gbAudio.left) {
        pk_gb_audio_set_rate(&g.gbAudio, rate);
    } else if (g.core && rate > 0) {
        blip_set_rates(g.core->getAudioChannel(g.core, 0), g.core->frequency(g.core), rate);
        blip_set_rates(g.core->getAudioChannel(g.core, 1), g.core->frequency(g.core), rate);
    }
}

bool pk_api_rom_patch(uint32_t expectAddr, const uint8_t* expect, int expectLen,
                      uint32_t addr, const uint8_t* value, int len) {
    if (!expect || !value || expectLen < 1 || expectLen > 64 || len < 1 || len > 4) return false;
    // The GBA's cart space, or a Game Boy cart's offsets behind PK_GB_ROM_TAG (pk_cheats_patch picks by the core).
    bool gbaRange = expectAddr >= 0x08000000u && (uint64_t) expectAddr + expectLen <= 0x0E000000u &&
        addr >= 0x08000000u && (uint64_t) addr + len <= 0x0E000000u;
    bool gbRange = expectAddr >= PK_GB_ROM_TAG && (uint64_t) expectAddr + expectLen <= PK_GB_ROM_TAG + 0x800000u &&
        addr >= PK_GB_ROM_TAG && (uint64_t) addr + len <= PK_GB_ROM_TAG + 0x800000u;
    if (!gbaRange && !gbRange) return false;
    pthread_rwlock_wrlock(&pk_coreLock);
    bool ok = g.core && pk_cheats_patch(g.core, expectAddr, expect, expectLen, addr, value, len);
    pthread_rwlock_unlock(&pk_coreLock);
    return ok;
}

void pk_api_rom_unpatch(void) {
    pthread_rwlock_wrlock(&pk_coreLock);
    if (g.core) {
        pk_coop_uninstall(g.core);
        pk_coop_lock_uninstall(g.core);
        pk_cheats_unpatch(g.core);
    }
    pthread_rwlock_unlock(&pk_coreLock);
}

char* pk_api_cheats_check(const char* code, int type, const char* directive) {
    return pk_cheats_check(code, type, directive);
}

bool pk_api_write(uint32_t addr, const uint8_t* src, int len) {
    if (!src || len <= 0) return false;
#ifdef PK_NDS_ENABLED
    pthread_rwlock_rdlock(&pk_coreLock);
    if (pk_nds_active()) {
        pthread_mutex_lock(&pk_ndsMemLock);
        bool ok = pk_nds_write(addr, src, len);
        pthread_mutex_unlock(&pk_ndsMemLock);
        pthread_rwlock_unlock(&pk_coreLock);
        return ok;
    }
    pthread_rwlock_unlock(&pk_coreLock);
#endif
    if (!g.core) return false;
    if (!pk_is_gba(g.core)) return pk_gb_write(g.core, addr, src, len);
    uint64_t end = (uint64_t) addr + (uint32_t) len;
    bool ram = (addr >= 0x02000000u && end <= 0x02040000u) ||
               (addr >= 0x03000000u && end <= 0x03008000u);
    if (!ram) return false;
    for (int i = 0; i < len; ++i) g.core->busWrite8(g.core, addr + (uint32_t) i, src[i]);
    return true;
}

bool pk_api_nds_code_write(uint32_t addr, const uint8_t* src, int len) {
    if (!src || len <= 0) return false;
#ifdef PK_NDS_ENABLED
    pthread_rwlock_rdlock(&pk_coreLock);
    bool ok = false;
    if (pk_nds_active()) {
        pthread_mutex_lock(&pk_ndsMemLock);
        ok = pk_nds_code_write(addr, src, len);
        pthread_mutex_unlock(&pk_ndsMemLock);
    }
    pthread_rwlock_unlock(&pk_coreLock);
    return ok;
#else
    (void) addr;
    return false;
#endif
}

bool pk_api_call_safe(void) {
    return g.core && pk_is_gba(g.core) && pk_call_safe(g.core);
}

int64_t pk_api_call(uint32_t fn, uint32_t a0, uint32_t a1, uint32_t a2, uint32_t a3) {
    const uint32_t args[4] = {a0, a1, a2, a3};
    uint32_t result;
    if (!g.core || !pk_call(g.core, fn, args, &result)) return -1;
    return (int64_t) result;
}

int64_t pk_api_call6(uint32_t fn, uint32_t a0, uint32_t a1, uint32_t a2, uint32_t a3, uint32_t a4, uint32_t a5) {
    const uint32_t args[6] = {a0, a1, a2, a3, a4, a5};
    uint32_t result;
    if (!g.core || !pk_call_args(g.core, fn, args, 6, &result)) return -1;
    return (int64_t) result;
}

bool pk_api_gb_call_at(uint32_t at, uint16_t fn, uint8_t a, uint8_t b, uint16_t hl) {
    return pk_gb_call_at(g.core, at, fn, a, b, hl, at > 0xFFFFu ? 4 : 2);
}

int pk_api_cheats_apply(const char* text) {
    pthread_rwlock_wrlock(&pk_coreLock);
    int count = g.core ? pk_cheats_apply(g.core, text, text ? strlen(text) : 0) : 0;
    pthread_rwlock_unlock(&pk_coreLock);
    return count;
}

bool pk_api_field_knows(uint32_t crc) { return pk_field_knows(crc) != 0; }

bool pk_api_field_configure(uint32_t crc) {
    return pk_field_configure(g.core && pk_is_gba(g.core) ? crc : 0) != 0;
}

int pk_api_field_state(void) {
#ifdef PK_NDS_ENABLED
    pthread_rwlock_rdlock(&pk_coreLock);
    if (pk_nds_active()) {
        pthread_mutex_lock(&pk_ndsMemLock);
        int state = pk_nds_field_bits();
        pthread_mutex_unlock(&pk_ndsMemLock);
        pthread_rwlock_unlock(&pk_coreLock);
        return state;
    }
    pthread_rwlock_unlock(&pk_coreLock);
#endif
    // The write lock: pk_field_observe keeps state of its own between calls.
    pthread_rwlock_wrlock(&pk_coreLock);
    int state = g.core && pk_is_gba(g.core) ? pk_field_observe(g.core) : 0;
    pthread_rwlock_unlock(&pk_coreLock);
    return state;
}

bool pk_api_field_wild(uint32_t addr, bool wasOff) {
    if (addr != 0 && (addr < 0x02000000u || addr >= 0x02040000u)) return false;
    if (!g.core || !pk_is_gba(g.core)) return false;
    pk_field_wild(addr, wasOff);
    return true;
}

int pk_api_field_step(bool runIndoors, int wildKeep) {
#ifdef PK_NDS_ENABLED
    pthread_rwlock_rdlock(&pk_coreLock);
    if (pk_nds_active()) {
        pthread_mutex_lock(&pk_ndsMemLock);
        pk_nds_set_wild_off(wildKeep < 100);
        int state = pk_nds_field_bits();
        pthread_mutex_unlock(&pk_ndsMemLock);
        pthread_rwlock_unlock(&pk_coreLock);
        return state;
    }
    pthread_rwlock_unlock(&pk_coreLock);
#endif
    if (wildKeep < 0) wildKeep = 0;
    if (wildKeep > 100) wildKeep = 100;
    pthread_rwlock_wrlock(&pk_coreLock);
    int state = g.core && pk_is_gba(g.core) ? pk_field_state(g.core, runIndoors, wildKeep) : 0;
    pthread_rwlock_unlock(&pk_coreLock);
    return state;
}

static bool pk_clockMoved;

/** The offset pk_api_set_clock_offset noted, taken by the core. Before a frame, and before the cartridge's clock is read
 * or set: set under the old offset, it moved by the difference a frame later. */
static void takeClockOffset(void) {
    if (g.core && __atomic_exchange_n(&pk_clockMoved, false, __ATOMIC_ACQUIRE)) pk_apply_clock_offset(g.core);
}

int64_t pk_api_gb_clock(void) {
    pthread_rwlock_wrlock(&pk_coreLock);
    takeClockOffset();
    int64_t clock = g.core ? pk_gb_clock_get(g.core) : -1;
    pthread_rwlock_unlock(&pk_coreLock);
    return clock;
}

bool pk_api_gb_clock_set(int64_t seconds) {
    pthread_rwlock_wrlock(&pk_coreLock);
    takeClockOffset();
    bool ok = g.core && pk_gb_clock_set(g.core, seconds);
    pthread_rwlock_unlock(&pk_coreLock);
    return ok;
}

void pk_api_set_clock_offset(int64_t seconds) {
    // Any thread, a game perhaps still closing on its own: only noted here, and the core takes it before its next frame
    // (a core that starts takes it by itself: pk_host.c).
    pk_clock_offset_seconds = seconds;
    __atomic_store_n(&pk_clockMoved, true, __ATOMIC_RELEASE);
}

void pk_api_set_tint(int red, int green, int blue) {
    pthread_rwlock_wrlock(&pk_coreLock);
    if (g.core && pk_is_gba(g.core)) pk_tint_set(g.core, red, green, blue);
    pthread_rwlock_unlock(&pk_coreLock);
}

int pk_api_look_blocks(const int32_t* addrs, const int32_t* lengths, const int32_t* crcs,
                       int count, const uint8_t* data, int size) {
    if (count < 0 || size < 0 || (count && (!addrs || !lengths || !crcs || !data))) return -1;
    pthread_rwlock_wrlock(&pk_coreLock);
    int result = -1;
    if (g.core && pk_is_gba(g.core)) {
        // Co-op shares the overlay store. Remove its hooks before replacing any blocks.
        pk_coop_uninstall(g.core);
        pk_coop_lock_uninstall(g.core);
        pk_cheats_unblock(g.core);
        int offset = 0;
        int i = 0;
        for (; i < count; i++) {
            uint32_t address = (uint32_t) addrs[i];
            int length = lengths[i];
            if (length < 1 || length > size - offset || address < 0x08000000u ||
                address >= 0x0E000000u || (uint32_t) length > 0x02000000u - (address & 0x01FFFFFFu) ||
                !pk_cheats_block(g.core, address, data + offset, length, (uint32_t) crcs[i])) break;
            offset += length;
        }
        if (i == count && offset == size) result = count;
        else pk_cheats_unblock(g.core);
    } else if (!count && !size) {
        result = 0;
    }
    pthread_rwlock_unlock(&pk_coreLock);
    return result;
}

int pk_api_look_repalette(const uint8_t* from, int fromBytes, const uint8_t* to, int toBytes) {
    if (!from || !to || fromBytes < 32 || fromBytes % 32 || toBytes != 32) return 0;
    pthread_rwlock_wrlock(&pk_coreLock);
    int swapped = g.core && pk_is_gba(g.core) ? pk_cheats_repalette(g.core, from, fromBytes / 32, to) : 0;
    pthread_rwlock_unlock(&pk_coreLock);
    return swapped;
}

bool pk_api_look_refresh(const uint8_t* palette, int paletteBytes) {
    pthread_rwlock_wrlock(&pk_coreLock);
    bool done = g.core && pk_is_gba(g.core) && pk_look_refresh(g.core, paletteBytes == 32 ? palette : NULL);
    pthread_rwlock_unlock(&pk_coreLock);
    return done;
}

void pk_api_follower_set(const uint8_t* frames, int frameBytes, const uint8_t* palette, int paletteBytes) {
    bool valid = frames && palette && frameBytes == PK_API_FOLLOWER_FRAME_BYTES &&
                 paletteBytes == PK_API_FOLLOWER_PALETTE_BYTES;
    pk_follower_set(valid ? frames : NULL, valid ? palette : NULL);
}

void pk_api_follower_show(bool on) {
    if (g.core && pk_is_gba(g.core)) pk_follower_show(g.core, on);
}

_Static_assert(PK_API_RIDE_FRAME_BYTES == PK_RIDE_BYTES, "ride sprite bytes");

void pk_api_ride_set(const uint8_t* frames, int frameBytes, const uint8_t* palette, int paletteBytes, int width) {
    bool valid = frames && palette && frameBytes == PK_API_RIDE_FRAME_BYTES &&
                 paletteBytes == 32 && (width == 32 || width == 64);
    pk_ride_set(valid ? frames : NULL, valid ? palette : NULL, width);
}

void pk_api_ride_show(bool on) {
    if (g.core && pk_is_gba(g.core)) pk_ride_show(g.core, on);
}

void pk_api_set_keys(uint32_t keys) {
#ifdef PK_NDS_ENABLED
    if (pk_nds_active()) {
        pk_nds_set_keys(keys);
        return;
    }
#endif
    if (g.core) {
        g.core->setKeys(g.core, keys);
    }
}

const int16_t* pk_api_audio(int* count) {
    *count = g.audioAvail > 0 ? g.audioAvail : 0;
    return g.audio;
}

/** pk_api_finish_save's frames go unheard. */
static void pkDropAudio(void) {
    pkDrainAudio();
    g.audioAvail = 0;
}

int pk_api_finish_save(int maxFrames) {
#ifdef PK_NDS_ENABLED
    if (pk_nds_active()) {
        pthread_mutex_lock(&pk_ndsMemLock);
        int ran = pk_nds_finish_save(maxFrames);
        pthread_mutex_unlock(&pk_ndsMemLock);
        return ran;
    }
#endif
    if (!g.core) return 0;
    return pk_finish_save(g.core, maxFrames, pkDropAudio);
}

bool pk_api_wide_knows(uint32_t crc) { return pk_wide_knows(crc) != 0; }

int pk_api_wide_addr_count(void) { return PK_WIDE_ADDRS; }

bool pk_api_wide_row(uint32_t crc, int32_t* out, int count) {
    return pk_wide_row(crc, out, count) != 0;
}

bool pk_api_wide_add_derived(uint32_t crc, uint32_t baseCrc, const int32_t* row, int count) {
    return row && count > 0 && pk_wide_add_derived(crc, baseCrc, row, count);
}

bool pk_api_wide_configure(uint32_t crc) {
#ifdef PK_NDS_ENABLED
    if (pk_nds_active()) {
        g.wideCrc = crc;
        pk_nds_wide_enable(crc != 0);
        if (!crc) g.wideW = g.wideH = 0;
        return crc != 0;
    }
#endif
    uint32_t want = g.core ? crc : 0;
    if (want != g.wideCrc) g.wideCrc = pk_wide_configure(want) ? want : 0;
    return g.wideCrc != 0;
}

void pk_api_wide_set_view(int x, int y, int width, int height) {
    g.viewX = x;
    g.viewY = y;
    g.viewW = width < 0 ? 0 : width > PK_WIDE_MAX_VIEW_W ? PK_WIDE_MAX_VIEW_W : width;
    g.viewH = height < 0 ? 0 : height > PK_WIDE_MAX_VIEW_H ? PK_WIDE_MAX_VIEW_H : height;
#ifdef PK_NDS_ENABLED
    if (pk_nds_active()) pk_nds_wide_window(g.viewX, g.viewY, g.viewW, g.viewH);
#endif
}

const void* pk_api_wide_video(void) { return g.wide; }
int pk_api_wide_width(void) { return g.wideW; }
int pk_api_wide_height(void) { return g.wideH; }
void pk_api_wide_set_draw(bool draw) { g.wideSkipNext = !draw; }
void pk_api_wide_set_out(void* ptr, size_t bytes) {
    if (!ptr) pk_wide_drop_cached_out();
    g.wideOut = (uint32_t*) ptr;
    g.wideOutCap = ptr ? bytes / sizeof(uint32_t) : 0;
}
bool pk_api_wide_used_out(void) { return g.wideUsedOut; }
void pk_api_wide_menu_wide(bool wide) { pk_wide_menu_bars(!wide); }
bool pk_api_wide_skipped(void) { return g.wideSkipped; }
int pk_api_wide_fault(void) { return g.core ? pk_wide_fault() : 0; }
bool pk_api_wide_wants_close(void) { return !g.wideW || pk_wide_wants_close(); }
int pk_api_wide_scene(void) {
#ifdef PK_NDS_ENABLED
    if (pk_nds_active()) return pk_nds_wide_scene();
#endif
    // A Game Boy game with EXPAND off has its scene too (pk_wide_probe): the companion's field read, the HUD and the
    // Game Boy helpers' NOT NOW go by it. Gated on wideW alone, it read OFF there for good (1.7.0 to 1.7.1-beta.5).
    return g.wideW || g.wideProbed ? pk_wide_scene() : PK_WIDE_SCENE_OFF;
}
bool pk_api_wide_in_battle(void) {
#ifdef PK_NDS_ENABLED
    if (pk_nds_active()) return (pk_nds_field_bits() & PK_NDS_FIELD_BATTLE) != 0;
#endif
    return pk_wide_in_battle() != 0;
}
bool pk_api_wide_in_menu(void) {
#ifdef PK_NDS_ENABLED
    if (pk_nds_active()) return (pk_nds_field_bits() & PK_NDS_FIELD_MENU) != 0;
#endif
    return pk_wide_in_menu() != 0;
}

static int apiFlightCall(struct mCore* core, uint32_t fn, const uint32_t args[4], uint32_t* r0) {
    return pk_call(core, fn, args, r0);
}

void pk_api_flight_configure(const uint32_t* words, int count) {
    pk_flight_set_call(apiFlightCall);
    pk_flight_configure(words && count >= PK_FLIGHT_WORDS ? words : NULL,
                        words && count >= PK_FLIGHT_WORDS ? PK_FLIGHT_WORDS : 0);
}

int pk_api_flight_take_off(void) {
    return g.core && pk_is_gba(g.core) ? pk_flight_take_off(g.core) : PK_FLIGHT_NOT_CONFIGURED;
}
void pk_api_flight_land(void) { pk_flight_land(); }
int pk_api_flight_route(const uint8_t* directions, int count) {
    static const uint8_t empty = 0;
    if (!directions && count > 0) return PK_FLIGHT_NOT_NOW;
    return pk_flight_route(directions ? directions : &empty, count);
}
void pk_api_flight_area(const uint8_t* bits, int count) { pk_flight_set_area(bits, count); }
bool pk_api_flight_area_turned(void) { return pk_flight_area_turned() != 0; }
int pk_api_flight_state(void) { return pk_flight_state(); }
int pk_api_flight_route_done(void) { return pk_flight_route_done(); }

bool pk_api_save_dirty(void) {
    return g.core && pk_save_dirty(g.core);
}

int pk_api_game_crashed(void) {
#ifdef PK_NDS_ENABLED
    if (pk_nds_active()) return pk_nds_game_crashed();
#endif
    return g.core ? pk_crash_state() : 0;
}

bool pk_api_save_read_only(void) {
    return g.core && g.saveReadOnly;
}

// WIDE: the core's frame is the size the configured game's rebuild expects (the GBA's 240 x 160, a Game Boy's 160 x 144).
static bool pkWideFrameFits(void) {
    return (int) g.vw == pk_wide_frame_w() && (int) g.vh == pk_wide_frame_h();
}

void pk_api_run_frame(void) {
#ifdef PK_NDS_ENABLED
    if (pk_nds_active()) {
        pthread_mutex_lock(&pk_ndsMemLock);
        pk_nds_run_frame();
        pthread_mutex_unlock(&pk_ndsMemLock);
        g.audioAvail = 2 * pk_nds_read_audio(g.audio, PK_AUDIO_SCRATCH_SAMPLES);
        g.wideSkipped = false;
        if (g.wide && g.wideCrc && g.viewW > 0 && g.viewH > 0 && (g.wideSkipNext || !pk_nds_frame_drawn())) {
            g.wideSkipped = true;
        } else if (pk_nds_scale() <= 1 && g.wide && g.wideCrc && g.viewW > 0 && g.viewH > 0 &&
                   pk_nds_wide_draw(g.wide, g.viewX, g.viewY, g.viewW, g.viewH)) {
            g.wideW = g.viewW;
            g.wideH = g.viewH;
        } else {
            g.wideW = g.wideH = 0;
        }
        return;
    }
#endif
    if (!g.core) {
        return;
    }
    takeClockOffset();
    if (g.rewindEntries > 0) {
        if (g.rewinding) {
            // Back one entry, then that frame runs to draw it. At the oldest one, stand still.
            pk_gb_follow_lost();   // FOLLOWER: rewound frames scroll backwards, no walk to follow
            if (!pk_rewind_restore(&g.rewind, g.core)) {
                g.audioAvail = 0;
                return;
            }
        } else if (++g.rewindTick >= PK_REWIND_INTERVAL) {
            g.rewindTick = 0;
            pk_rewind_append(&g.rewind, g.core);
        }
    }
    g.core->runFrame(g.core);
    if (pk_is_gba(g.core)) {
        pk_rest_note(g.core);
        pk_crash_note(g.core);
    }
    if (pk_is_gba(g.core)) {   // coop-lock (plan 5 Task 5): RAM only, under the read lock (an uninstall takes the write lock)
        if (pk_coop_lock_installed()) {
            pthread_rwlock_rdlock(&pk_coreLock);
            if (g.core) pk_coop_lock_tick(g.core);
            pthread_rwlock_unlock(&pk_coreLock);
        }
        pk_flight_tick(g.core);   // FREE FLIGHT's next step (nothing until a game configures it)
        // Its shadow, clouds and bird; with EXPAND drawing its picture next, the clouds go over that (pk_flight_draw_wide).
        bool wideNext = g.wide && g.wideCrc && g.viewW > 0 && g.viewH > 0 && g.viewW <= PK_WIDE_MAX_VIEW_W &&
            g.viewH <= PK_WIDE_MAX_VIEW_H && pkWideFrameFits() && !g.wideSkipNext;
        if (sizeof(color_t) == 4) pk_flight_draw((uint32_t*) g.video, (int) g.vw, (int) g.vh, (int) g.vw, !wideNext);
    } else if (sizeof(color_t) == 4) {
        pk_gb_follow_frame(g.core, (uint32_t*) g.video, (int) g.vw, (int) g.vh, (int) g.vw);   // FOLLOWER on Crystal
    }
    pkDrainAudio();
    // WIDE: only with a game it knows and a window set. 32-bit colour, like the screen's upload.
    struct PkWideView v = { g.viewX, g.viewY, g.viewW, g.viewH };
    g.wideSkipped = false;
    g.wideProbed = false;
    g.wideUsedOut = false;
    if (g.wide && g.wideCrc && v.w > 0 && v.h > 0 && v.w <= PK_WIDE_MAX_VIEW_W && v.h <= PK_WIDE_MAX_VIEW_H &&
        sizeof(color_t) == 4 && pkWideFrameFits() && g.wideSkipNext) {
        pk_wide_skip(g.core, (const uint32_t*) g.video);
        g.wideSkipped = true;
    } else if (g.wide && g.wideCrc && v.w > 0 && v.h > 0 && v.w <= PK_WIDE_MAX_VIEW_W && v.h <= PK_WIDE_MAX_VIEW_H &&
        sizeof(color_t) == 4 && pkWideFrameFits()) {
        size_t need = (size_t) v.w * (size_t) v.h;
        uint32_t* dst = (g.wideOut && need <= g.wideOutCap) ? g.wideOut : g.wide;
        pk_wide_view(g.core, (const uint32_t*) g.video, dst, v, NULL);
        pk_flight_draw_wide(dst, v.w, v.h, v.x, v.y);   // FREE FLIGHT's clouds over the whole picture
        g.wideUsedOut = (dst == g.wideOut && g.wideOut != NULL);
        g.wideW = v.w;
        g.wideH = v.h;
        if (pk_wide_fault()) {
            // It faulted drawing (and switched itself off): this game shows the plain frame from now on.
            LOGI("WIDE switched off: signal %d while drawing", pk_wide_fault());
            g.wideCrc = 0;
            g.wideW = g.wideH = 0;
        }
    } else if (g.wide && g.wideCrc && !pk_is_gba(g.core) && pkWideFrameFits()) {
        // A Game Boy game with EXPAND off: its scene alone (the FIELD HUD's field read), nothing drawn.
        pk_wide_probe(g.core, (const uint32_t*) g.video, g.wideSkipNext);
        g.wideW = g.wideH = 0;
        g.wideProbed = true;
    } else {
        g.wideW = g.wideH = 0;
    }
}

// coop-lock (plan 5 Task 5): what pk_coop_lock_jni.c needs of the player's core (pk_core_access.h)
void pk_core_rdlock(void) { pthread_rwlock_rdlock(&pk_coreLock); }
void pk_core_wrlock(void) { pthread_rwlock_wrlock(&pk_coreLock); }
void pk_core_unlock(void) { pthread_rwlock_unlock(&pk_coreLock); }
int pk_core_is_gba(const struct mCore* core) { return pk_is_gba(core); }
uint32_t pk_core_call(struct mCore* core, uint32_t fn, const uint32_t args[4]) {   // a pk_coop_call_fn
    uint32_t r0;
    return pk_call(core, fn, args, &r0) ? r0 : 0xFFFFFFFFu;
}

// --- memory / ROM introspection (for the companion / telemetry read) --------

void pk_read_range(struct mCore* core, uint32_t addr, uint8_t* dst, int len) {
    int i = 0;
    // Bytes up to a word boundary first: busRead32 behaves like the CPU's own
    // LDR, which rounds an unaligned address down and rotates the word, so a
    // range starting at an odd address came back with every 4th byte taken
    // from 4 bytes earlier (Unbound's owned-dex flags start at ...8B9, which
    // turned GIBLE's bit into GALLADE's).
    for (; i < len && ((addr + i) & 3); i++) {
        dst[i] = (uint8_t) core->busRead8(core, addr + i);
    }
    for (; i + 4 <= len; i += 4) {
        uint32_t v = core->busRead32(core, addr + i);
        dst[i] = (uint8_t) v;
        dst[i + 1] = (uint8_t) (v >> 8);
        dst[i + 2] = (uint8_t) (v >> 16);
        dst[i + 3] = (uint8_t) (v >> 24);
    }
    for (; i < len; i++) {
        dst[i] = (uint8_t) core->busRead8(core, addr + i);
    }
}

// Game Boy Color: WRAM bank B's D000-DFFF read by its own address, (B << 16) | addr, whatever SVBK maps
// at D000 right now - Crystal keeps its state in bank 1 but switches D000 to other banks mid-frame
// (Gen2Reader's wramx). False for any other address, which reads over the bus as before.
static bool pk_gb_read_banked(struct mCore* core, uint32_t addr, uint8_t* dst, int len) {
    if (addr < 0x10000u || core->platform(core) != mPLATFORM_GB) {
        return false;
    }
    struct GB* gb = core->board;
    uint32_t bank = addr >> 16, off = addr & 0xFFFFu;
    if (bank >= 0x10u) {
        // The cart's battery RAM, bank (B - 0x10)'s A000-BFFF (Gen2Reader's cartRam): Gen 2 keeps its PC boxes there.
        size_t at = (size_t) (bank - 0x10u) * 0x2000u + (off - 0xA000u);
        if (off < 0xA000u || off + (uint32_t) len > 0xC000u || !gb->memory.sram || at + (size_t) len > gb->sramSize) {
            memset(dst, 0, (size_t) len);
        } else {
            memcpy(dst, gb->memory.sram + at, (size_t) len);
        }
        return true;
    }
    if (bank > 7 || off < 0xD000u || off + (uint32_t) len > 0xE000u || !gb->memory.wram) {
        memset(dst, 0, (size_t) len);
    } else {
        memcpy(dst, gb->memory.wram + bank * GB_SIZE_WORKING_RAM_BANK0 + (off - 0xD000u), (size_t) len);
    }
    return true;
}

// A GBA cart range read from our own mapping of the ROM file instead of over the bus. mGBA reads the ROM through a
// mapping of the file until something first writes to it (a cheat, a game option's patch, a game's AGBPrint on a
// 32 MB ROM...), then swaps in a copy and unmaps the file (_pristineCow) - without our lock when it happens mid-frame,
// so an IO thread's ROM read in flight faulted on the unmapped page (GBALoad32 from pkReadBytes, Crashlytics 1.3.1 on
// the Thor and the Odin). This mapping only goes in pk_api_deinit, under the write lock. It holds the file's bytes,
// which is what these reads want anyway (pk_cheats_overlay). False for anything else: past the file's end, not the cart.
static bool pk_read_rom_file(uint32_t addr, uint8_t* dst, int len) {
    if (!g.romFile || addr < BASE_CART0 || addr + (uint32_t) len > BASE_CART_SRAM || addr + (uint32_t) len < addr) {
        return false;
    }
    uint32_t off = addr & (SIZE_CART0 - 1);
    if ((size_t) off + (size_t) len > g.romFileSize) {
        return false;
    }
    memcpy(dst, g.romFile + off, (size_t) len);
    return true;
}

// Direct memcpy fast-path for contiguous GBA EWRAM (0x02000000..0x02040000) and IWRAM (0x03000000..0x03008000),
// avoiding 73,728 virtual busRead32() calls per 288 KB RamSnapshot capture and skipping ROM-only pk_cheats_overlay().
static bool pk_gba_read_ram(struct mCore* core, uint32_t addr, uint8_t* dst, int len) {
#if !defined(__BIG_ENDIAN__) && (!defined(__BYTE_ORDER__) || __BYTE_ORDER__ == __ORDER_LITTLE_ENDIAN__)
    if (!pk_is_gba(core) || len <= 0) {
        return false;
    }
    struct GBA* gba = core->board;
    uint64_t end = (uint64_t) addr + (uint32_t) len;
    if (addr >= 0x02000000u && end <= 0x02040000u && gba->memory.wram) {
        memcpy(dst, (const uint8_t*) gba->memory.wram + (addr - 0x02000000u), (size_t) len);
        return true;
    }
    if (addr >= 0x03000000u && end <= 0x03008000u && gba->memory.iwram) {
        memcpy(dst, (const uint8_t*) gba->memory.iwram + (addr - 0x03000000u), (size_t) len);
        return true;
    }
#else
    (void) core;
    (void) addr;
    (void) dst;
    (void) len;
#endif
    return false;
}

// BG0HOFS..BG3VOFS are write-only: a bus read gives whatever the CPU fetched last. mGBA keeps what was written.
static bool pk_gba_read_scroll(struct mCore* core, uint32_t addr, uint8_t* dst, int len) {
    if (!pk_is_gba(core) || addr < 0x04000010u || len <= 0 || (uint64_t) addr + (uint32_t) len > 0x04000020u) {   // (64 bits: a garbage pointer near the top wraps)
        return false;
    }
    const struct GBA* gba = core->board;
    for (int i = 0; i < len; ++i) {
        uint32_t off = addr - 0x04000000u + (uint32_t) i;
        dst[i] = (uint8_t) (gba->memory.io[off >> 1] >> ((off & 1) * 8));
    }
    return true;
}

bool pk_api_read(uint32_t addr, uint8_t* dst, int len) {
    if (len <= 0 || !dst) {
        return false;
    }
    pthread_rwlock_rdlock(&pk_coreLock);
    bool ok = false;
#ifdef PK_NDS_ENABLED
    if (pk_nds_active()) {
        if (addr >= PK_NDS_ROM_WINDOW) {
            pk_nds_read(addr, dst, len);
        } else {
            pthread_mutex_lock(&pk_ndsMemLock);
            pk_nds_read(addr, dst, len);
            pthread_mutex_unlock(&pk_ndsMemLock);
        }
        ok = true;
    } else
#endif
    if (g.core != NULL) {
        ok = true;
        if (pk_gb_read_banked(g.core, addr, dst, len)) {
            // a Color cart's WRAM bank, read by bank
        } else if (pk_gba_read_ram(g.core, addr, dst, len)) {
            // GBA EWRAM / IWRAM directly
        } else if (pk_gba_read_scroll(g.core, addr, dst, len)) {
            // the backgrounds' scroll registers, as the game last wrote them
        } else if (pk_read_rom_file(addr, dst, len)) {
            // the ROM, from the file
        } else {
            pk_read_range(g.core, addr, dst, len);
            // The ROM as the file has it, under any cheat's hook or ROM patch: the
            // Poller identifies hacks by hashing it (see pk_cheats.c).
            pk_cheats_overlay(addr, dst, len);
        }
    }
    pthread_rwlock_unlock(&pk_coreLock);
    return ok;
}

uint32_t pk_api_ra_read_memory(uint32_t address, uint8_t* out, uint32_t bytes) {
    pthread_rwlock_rdlock(&pk_coreLock);
    uint32_t done;
#ifdef PK_NDS_ENABLED
    if (pk_nds_active()) {
        pthread_mutex_lock(&pk_ndsMemLock);
        done = pk_ra_read_memory(g.core, address, out, bytes);
        pthread_mutex_unlock(&pk_ndsMemLock);
    } else
#endif
    {
        done = pk_ra_read_memory(g.core, address, out, bytes);
    }
    pthread_rwlock_unlock(&pk_coreLock);
    return done;
}

bool pk_api_rom_code(char out[5]) {
    memset(out, 0, 5);
    pthread_rwlock_rdlock(&pk_coreLock);
    bool ok = false;
#ifdef PK_NDS_ENABLED
    if (pk_nds_active()) {
        ok = pk_nds_rom_code(out);
    } else
#endif
    if (g.core) {
        if (!pk_is_gba(g.core)) {
            ok = true;   // no GBA header (0xAC would be GB ROM bytes)
        } else if (pk_read_rom_file(0x080000ACu, (uint8_t*) out, 4)) {
            ok = true;
        } else {
            pk_read_range(g.core, 0x080000ACu, (uint8_t*) out, 4);
            pk_cheats_overlay(0x080000ACu, (uint8_t*) out, 4);
            ok = true;
        }
    }
    pthread_rwlock_unlock(&pk_coreLock);
    return ok;
}

int64_t pk_api_rom_size(void) {
    pthread_rwlock_rdlock(&pk_coreLock);
    int64_t size = 0;
#ifdef PK_NDS_ENABLED
    if (pk_nds_active()) {
        size = (int64_t) pk_nds_rom_size();
    } else
#endif
    if (g.core) {
        size = (int64_t) g.core->romSize(g.core);
    }
    pthread_rwlock_unlock(&pk_coreLock);
    return size;
}

bool pk_api_rom_read(int64_t off, uint8_t* dst, int len) {
    if (off < 0 || len <= 0) {
        return false;
    }
    bool ok = false;
    pthread_rwlock_rdlock(&pk_coreLock);
    if (g.core && g.core->platform(g.core) == mPLATFORM_GB) {
        struct GB* gb = g.core->board;
        if (gb->memory.rom && (size_t) off + (size_t) len <= gb->pristineRomSize) {
            memcpy(dst, (const uint8_t*) gb->memory.rom + off, (size_t) len);
            pk_cheats_overlay_gb((uint32_t) off, dst, len);   // the cart's own bytes under the game options' patches
            ok = true;
        }
    }
    pthread_rwlock_unlock(&pk_coreLock);
    return ok;
}
