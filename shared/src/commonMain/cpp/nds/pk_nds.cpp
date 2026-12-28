// The app's first Nintendo DS core: melonDS (third_party/melonds, 1.1), as pk_ndsm_* behind pk_nds.h (pk_nds_core.cpp
// hands it the calls while it runs; pk_nds_cores.h). See pk_nds.h for who calls what.
//
// Saves: the game writes its flash a sector at a time over many frames; each write marks the save dirty
// (pk_nds_platform.cpp's onSave). Once writes settle, replace the battery file in one step.
// If the replacement fails, keep the staged data and retry while the core is running.
//
// States: melonDS's own format behind a small header of ours carrying the save memory's CRC32 when the state was
// made, so pk_nds_state_matches_save can tell (like the GBA's pkStateMatchesSave) whether loading it would put an
// older save back: melonDS states carry the cart's save memory, and a load writes it to the file here as mGBA does.

#include "pk_nds.h"
#include "pk_nds_cores.h"
#include "pk_nds_platform.h"
#include "pk_nds_field.h"
#include "pk_nds_main_screen.h"
#include "pk_nds_frame.h"
#include "pk_nds_slot2.h"
#include "pk_nds_call.h"
#include "pk_nds_wide.h"
#include "pk_nds_smooth.h"
#include "pk_nds_music.h"
#ifdef PK_NDS_GL
#include "pk_nds_gl.h"
#endif
#include "pk_nds_save.h"
#include "pk_nds_language.h"

#include <NDS.h>
#include <NDSCart.h>
#include <GBACart.h>
#include <GPU.h>
#include <GPU3D_Soft.h>
#include <SPU.h>
#include <RTC.h>
#include <Savestate.h>
#include <Args.h>
#include <AREngine.h>

#ifdef __ANDROID__
#include <android/log.h>
#include <android/native_window.h>
#endif

#ifndef _WIN32
#include <fcntl.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>
#endif

#include <algorithm>
#include <atomic>
#include <cerrno>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <ctime>
#include <memory>
#include <new>
#include <string>
#include <vector>

#include <zlib.h>

#if defined(__aarch64__) || defined(__ARM_NEON)
#include <arm_neon.h>
#endif

#ifdef __ANDROID__
#define LOG_TAG "pokedaisy/nds"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#else
#define LOGI(...) do { fprintf(stderr, "pokedaisy/nds: " __VA_ARGS__); fputc('\n', stderr); } while (0)
#define LOGE(...) do { fprintf(stderr, "pokedaisy/nds: ERROR: " __VA_ARGS__); fputc('\n', stderr); } while (0)
#endif

using namespace melonDS;

extern "C" {
static void expWrite16(uint32_t a, uint16_t v);   // the code-patch helpers' writes, the JIT told (below)
}

namespace {

constexpr u32 STATE_MAGIC = PK_NDS_STATE_MAGIC_MELONDS;
constexpr u32 STATE_VERSION = 1;
constexpr u32 ROM_WINDOW = 0x08000000; // pk_nds_read: the cart's ROM file from here

struct Ds {
    NDS* nds = nullptr;
    PkNdsHost host {};
    pk::nds::BatterySave battery;
    bool saveBlocked = false; // pk_nds_save_read_only: the save opened read-only, or none can be made there
    pk::nds::AsyncBatteryFlusher flusher;
    bool loadingState = false;
    u32 keys = 0;
    pk::nds::TopScreen top;
    u32 bottom[PK_NDS_W * PK_NDS_H] {};
    bool bottomNeeded = true;                // false lets melonDS skip Engine B when no bottom view is visible
    std::vector<s16> audio;
    int audioFrames = 0;
    int sampleRate = 48000;
    const PkNdsFieldGame* field = nullptr;   // the field read's table entry for this cart, if any
    bool wide = false;                       // EXPAND on (pk_nds_wide_enable)
    bool draw = true, drawNext = true;       // this frame / the next one is shown (pk_nds_set_draw: fast-forward's skips)
    bool drawn = true;                       // the last frame was drawn (pk_nds_frame_drawn)
    int fieldBits = 0;                       // the field read after the last frame
    PkNdsMainScreen mainPick;                // a game played on the lower screen: which one is the main picture
    bool wildOff = false;                    // WILD ENCOUNTERS OFF (pk_nds_field.cpp holds the map's rates at 0)
    bool keepStartMenu = false;              // DS LAYOUT floats the X menu: it comes back after a screen left by touch
    PkNdsHelpers helpers {};                 // EXP SHARE, LEVEL CAP, ALWAYS CATCH, LOW HP BEEP, EASY FISHING, FIELD POISON (pk_nds_helpers_tick)
    bool hmFree = false;                     // NO HMS NEEDED (pk_nds_call_hm_free_frame: its hooks in or out)
    bool smooth = false;                     // DS 60 FPS on (pk_nds_set_smooth)
    int battleZoom = 100;                    // BATTLE ZOOM, percent (pk_nds_set_battle_zoom)
    s32 zoomShown = 0x1000;                  // the 3D's view as drawn now (GPU3D::PkZoom), eased toward the wanted one
    pk::nds::Slot2Save slot2;                // the GBA game in Slot 2: its save, waiting for the host (pk_nds_slot2.h)
    bool cpuBoost = false;                   // DS CPU BOOST: the ARM9 at twice the DS's clock (setArm9Shift)
    int menuLitFrames = 0;                   // frames this menu screen has been lit (its closing fade comes after)
    int scaleWant = 1;                       // DS RESOLUTION: 1 = the software renderer, 2-8 the GPU's (pk_nds_gl.h)
    bool scalePending = false;
    bool presented = false;                  // the last frame went out through the GPU path's window
    int captureRun = 0;                      // GPU path: frames that captured the 3D since the last long gap (pk_nds_gpu_waits)
    int sinceCapture = 1 << 20;              // ...and frames since the last one
    int winX = 0, winY = 0, winW = PK_NDS_W, winH = PK_NDS_H;   // EXPAND's window (the screen without it)
    u32 topArgb[PK_NDS_W * PK_NDS_H] {};     // GPU mode: the top screen's 1x copy as melonDS draws (EXPAND reads it)
    bool romIsMmap = false;                  // true when ROM buffer is MAP_PRIVATE mmap-backed
};

Ds* ds = nullptr;
// Optional host callbacks to temporarily release pk_ndsMemLock during post-frame presentation/audio/save flush.
void (*memLockFn)(void) = nullptr;
void (*memUnlockFn)(void) = nullptr;
// The stylus, set from any thread (the bottom screen's view): bit 31 = down, x in bits 8-15, y in bits 0-7.
std::atomic<u32> touch {0};

void onSave(PkNdsHost* host, const uint8_t* data, uint32_t len, uint32_t, uint32_t)
{
    (void) data;
    (void) len;
    if (!ds || host != &ds->host || ds->loadingState) return;
    ds->battery.markDirty();
}

void onGbaSave(PkNdsHost* host, const uint8_t*, uint32_t)
{
    if (ds && host == &ds->host && !ds->loadingState) ds->slot2.wrote();
}

void harvestBatteryResult()
{
    if (!ds) return;
    bool ok = false;
    if (ds->flusher.pollResult(ok)) {
        const bool alreadyFailed = ds->battery.failed();
        ds->battery.noteAsyncResult(ok);
        if (!ok && !alreadyFailed) LOGE("can't commit the save %s", ds->battery.path.c_str());
    }
}

void onStop(PkNdsHost*, int reason) { LOGI("DS stopped (reason %d)", reason); }

// The game has crashed: its ARM9 runs off into addresses with no code in them, which melonDS says at every step (46,000
// lines in a bug report's log, the useful ones pushed out of it), or it stands in the abort handler for good after one bad
// read or jump (its mode at each frame's end: never seen in play, every frame after a crash). Counted while the player's
// DS runs a frame, not STEADY's copy of it. Emu thread.
bool inFrame;
unsigned badJumps;          // ...in this frame
int crashFrames;            // frames in a row with one, or ending in the abort handler
constexpr u32 CPU_MODE_ABORT = 0x17;
constexpr int CRASH_FRAMES = 30;
int framesSinceStart;       // ...since the start or the last state load
bool crashedAtStart;        // it was crashed within a second of that
constexpr int START_FRAMES = 60;
unsigned badJumpLines;      // said so far: the first few, then every time their number is a power of two

bool lostItsWay(const char* msg)
{
    if (!strstr(msg, "PC in non executable region")) return false;
    if (inFrame && strncmp(msg, "ARMv5", 5) == 0) badJumps++;
    const unsigned n = ++badJumpLines;
    return n > 4 && (n & (n - 1)) != 0;
}

void onLog(int level, const char* msg)
{
    if (lostItsWay(msg)) return;
#ifdef __ANDROID__
    if (level >= Platform::Warn) __android_log_print(level >= Platform::Error ? ANDROID_LOG_ERROR : ANDROID_LOG_WARN, LOG_TAG, "%s", msg);
#else
    if (level >= Platform::Warn) fprintf(stderr, "pokedaisy/nds: %s\n", msg);
#endif
}

#ifndef _WIN32
void unmapRom(u8* ptr, size_t size, void*)
{
    if (ptr && size) munmap(ptr, size);
}
#endif

bool readFile(const char* path, std::vector<u8>& out)
{
    FILE* f = fopen(path, "rb");
    if (!f) return false;
    fseek(f, 0, SEEK_END);
    long n = ftell(f);
    fseek(f, 0, SEEK_SET);
    out.resize(n > 0 ? n : 0);
    bool ok = n <= 0 || fread(out.data(), 1, n, f) == (size_t) n;
    fclose(f);
    return ok;
}

// melonDS draws 0xAARRGGBB words; the screen (EmulatorView) uploads RGBA bytes, i.e. 0xAABBGGRR words.
void convert(const u32* src, u32* dst)
{
    if (!src) return;
    constexpr int kPixels = PK_NDS_W * PK_NDS_H;
    int i = 0;
#if defined(__aarch64__) || defined(__ARM_NEON)
    const uint8x16_t opaque = vdupq_n_u8(0xFF);
    for (; i + 16 <= kPixels; i += 16) {
        uint8x16x4_t px = vld4q_u8(reinterpret_cast<const uint8_t*>(src + i));
        uint8x16_t tmp = px.val[0];
        px.val[0] = px.val[2];
        px.val[2] = tmp;
        px.val[3] = opaque;
        vst4q_u8(reinterpret_cast<uint8_t*>(dst + i), px);
    }
#endif
    for (; i < kPixels; i++) {
        u32 p = src[i];
        dst[i] = 0xFF000000u | ((p & 0xFF) << 16) | (p & 0xFF00) | ((p >> 16) & 0xFF);
    }
}

u32 saveCrc(const u8* data, size_t len) { return (u32) crc32(0, data, (uInt) len); }

// GAME CLOCK (pk_nds_set_clock_offset): seconds added to the device's time when the DS clock is set (at boot, after a
// state load, and as it changes). File-wide, so it's there before the core starts. The app may set it from another thread
// while the last game is still closing, so a change is only noted there and reaches the clock before the next frame.
std::atomic<int64_t> clockOffset {0};
std::atomic<bool> clockMoved {false};

void setClock()
{
    time_t now = time(nullptr) + (time_t) clockOffset.load();
    struct tm t {};
    localtime_r(&now, &t);
    ds->nds->RTC.SetDateTime(t.tm_year + 1900, t.tm_mon + 1, t.tm_mday, t.tm_hour, t.tm_min, t.tm_sec);
}

// DS CPU BOOST: the ARM9 at 2^shift times the bus clock (1 = a DS; 2 = twice that, as a DSi runs it), switched live the
// way DSi::Set_SCFG_Clock9 does: its timestamps rescaled, its memory timings redone, and the JIT's blocks (their cycle
// counts) dropped. A game that ran out of time in a frame (HeartGold walking: a 30 fps overworld held for 3 or 4 refreshes
// every few steps, headless) gets its frames done; one that waits for the next frame anyway waits longer, nothing else.
// States are always taken and read at the DS's own clock: melonDS stores the timestamps as they are.
void setArm9Shift(u32 shift, bool resetJit = true)
{
    NDS* n = ds->nds;
    if (n->ARM9ClockShift == shift) return;
    n->ARM9Timestamp >>= n->ARM9ClockShift;
    n->ARM9Target >>= n->ARM9ClockShift;
    n->ARM9ClockShift = shift;
    n->ARM9Timestamp <<= shift;
    n->ARM9Target <<= shift;
    if (resetJit) {
        n->ARM9.UpdateRegionTimings(0x00000, 0x100000);
#ifdef JIT_ENABLED
        n->JIT.ResetBlockCache();
#endif
    }
}

u32 boostShift() { return ds->cpuBoost ? 2 : 1; }

// BATTLE ZOOM: the 3D's view the scene of the last field read wants. A battle that's all 3D (Black's) stands back; its
// boxes, text and the touch screen are 2D and stay as they are.
s32 zoomWanted()
{
    const bool zoomed = ds->battleZoom > 100 && (ds->fieldBits & PK_NDS_FIELD_BATTLE) && pk_nds_battle_3d(ds->field) &&
                        !pk_nds_plays_lower(ds->field);   // Conquest's battlefield is touched: the taps go by the game's own view
    return zoomed ? (0x1000 * 100 + ds->battleZoom / 2) / ds->battleZoom : 0x1000;
}

} // namespace

namespace pk::nds {

bool TopScreen::bind(uint32_t* dst, size_t bytes)
{
    if (dst && bytes < sizeof(pixels)) return false;
    output = dst;
    usedOutput = false;
    return true;
}

void TopScreen::beforeFrame(bool draw, const uint32_t* back)
{
    usedOutput = false;
    // FinishFrame flips even on a skip. A later skip (e.g. with display capture) can reuse
    // the last drawn buffer without producing a picture for the host.
    if (!draw && pending && pending == back) sync();
}

void TopScreen::drawSoftware(const uint32_t* src)
{
    convert(src, output ? output : pixels);
    usedOutput = output != nullptr;
    pending = usedOutput ? src : nullptr;
}

void TopScreen::drawOwn(const uint32_t* src)
{
    convert(src, pixels);
    usedOutput = false;
    pending = nullptr;
}

void TopScreen::sync()
{
    if (!pending) return;
    convert(pending, pixels);
    pending = nullptr;
}

// A screen of one colour (a 16 x 12 grid of its pixels alike): black between scenes, or the top screen while a game's
// menu is on the touch screen alone.
static bool oneColour(const u32* px)
{
    const u32 first = px[0] & 0xFFFFFF;
    for (int gy = 0; gy < 12; gy++)
        for (int gx = 0; gx < 16; gx++)
            if ((px[(gy * PK_NDS_H / 12 + PK_NDS_H / 24) * PK_NDS_W + gx * PK_NDS_W / 16 + PK_NDS_W / 32] & 0xFFFFFF) != first) return false;
    return true;
}

int TopScreen::screenBits(int bits, const uint32_t* bottom) const
{
    // Channel order doesn't affect uniformity. The bottom LCD's pixels already account
    // for screen swaps, including a disabled Engine B driving the top LCD.
    return pk_nds_field_screen_bits(bits, oneColour(pending ? pending : pixels), oneColour(bottom));
}

} // namespace pk::nds

extern "C" {

bool pk_nds_is_rom(const char* path)
{
    if (!path || !*path) return false;
    FILE* f = fopen(path, "rb");
    if (!f) return false;
    u8 h[0x160];
    bool ok = fread(h, 1, sizeof(h), f) == sizeof(h);
    fclose(f);
    // The Nintendo logo's CRC16, the same on every DS cart.
    return ok && h[0x15C] == 0x56 && h[0x15D] == 0xCF;
}

// The console's language for the next pk_ndsm_init's firmware (pk_nds_set_language; -1 = the generated firmware's English).
static std::atomic<int> firmwareLanguage {-1};

void pk_ndsm_set_language(int language) { firmwareLanguage.store(language); }

bool pk_ndsm_init(const char* romPath, const char* savePath, int sampleRate)
{
    pk_ndsm_deinit();
    if (!romPath || !*romPath) {
        LOGE("can't read the ROM");
        return false;
    }
    // Map MAP_PRIVATE so 128-512 MB DS ROMs stay clean, kernel-evictable pages on iOS (copy-on-write only for the
    // 2 KB secure area if SetCart re-encrypts it), falling back to a heap read if mmap fails. Not on Android: ROMs
    // there often sit in a linked folder on the SD card, read through FUSE, so the emu thread would page-fault on
    // storage mid-frame, and a pulled card or a file rewritten in place would end the app with SIGBUS (the heap copy
    // keeps playing).
    NDSCart::ROMBuffer rom {nullptr, NDSCart::ROMDeleter{}};
    u32 romLen = 0;
    bool romIsMmap = false;
#if !defined(_WIN32) && !defined(__ANDROID__)
    const char* disableMmap = std::getenv("PK_NDS_DISABLE_MMAP");
    if (!disableMmap || strcmp(disableMmap, "1") != 0) {
        int fd = open(romPath, O_RDONLY);
        if (fd >= 0) {
            struct stat st {};
            if (fstat(fd, &st) == 0 && st.st_size >= 0x200 && st.st_size <= (512L << 20)) {
                size_t mapSize = (size_t) st.st_size;
                void* mapped = mmap(nullptr, mapSize, PROT_READ | PROT_WRITE, MAP_PRIVATE, fd, 0);
                if (mapped != MAP_FAILED) {
                    rom = NDSCart::ROMBuffer(static_cast<u8*>(mapped), NDSCart::ROMDeleter{unmapRom, mapSize, nullptr});
                    romLen = (u32) mapSize;
                    romIsMmap = true;
                }
            }
            close(fd);
        }
    }
#endif
    if (!romLen) {
        if (FILE* f = fopen(romPath, "rb")) {
            fseek(f, 0, SEEK_END);
            long n = ftell(f);
            fseek(f, 0, SEEK_SET);
            if (n >= 0x200 && n <= (512L << 20)) {
                // No memory for it (a 512 MB cart in a 32-bit process): the game doesn't start, the app goes on.
                std::unique_ptr<u8[]> heap(new (std::nothrow) u8[(size_t) n]);
                if (heap && fread(heap.get(), 1, (size_t) n, f) == (size_t) n) {
                    rom = NDSCart::MakeROMBuffer(std::move(heap));
                    romLen = (u32) n;
                }
            }
            fclose(f);
        }
    }
    if (!romLen) {
        LOGE("can't read the ROM");
        return false;
    }
    ds = new Ds();
    ds->romIsMmap = romIsMmap;
    ds->host = PkNdsHost {onSave, onStop, nullptr, onGbaSave};
    ds->sampleRate = sampleRate;
    pkNdsSetLog(onLog);

    std::vector<u8> save;
    if (savePath && *savePath) {
        ds->battery.path = savePath;
        if (readFile(savePath, save)) {
            if (FILE* probe = fopen(savePath, "r+b")) {
                fclose(probe);
            } else if (errno == EACCES || errno == EPERM || errno == EROFS) {
                ds->battery.readOnly = true;
                ds->saveBlocked = true;
                LOGI("save opened read-only (new saves won't persist): %s", savePath);
            }
        } else if (FILE* probe = fopen(savePath, "ab")) {
            // No save yet: whether one can be made there. The empty file goes again, the game's first save makes it.
            const bool empty = ftell(probe) == 0;
            fclose(probe);
            if (empty) remove(savePath);
        } else {
            ds->saveBlocked = true;
            LOGI("no save can be made there (new saves won't persist): %s", savePath);
        }
    }

    NDSArgs args;
    args.OutputSampleRate = sampleRate;
#ifdef JIT_ENABLED
    // The JIT with fast memory: the DS's memory mapped where the compiled code reaches it directly, a fault mapping a
    // page or sending the access to the slow path. The fault handler (ARMJIT_Memory::SigsegvHandler) is melonDS's own,
    // set up with the JIT whether fast memory is on or not; it takes only faults in compiled code and passes the rest to
    // the handler before it (crash reporting's, set up at app start; pk_wide.c's guard). Off where melonDS can't
    // (IsFastMemSupported: page sizes other than 4 / 16 KB), or by us running translated (pk_nds_abi_translated); 32-bit
    // ARM has no JIT at all.
    // A host may ask for less (no host but the Switch's does): PK_NDS_INTERP = the interpreter, PK_NDS_NOFASTMEM = the
    // JIT without fast memory. The Switch's host sets them for a start after one with more didn't get going
    // (switch_host.c); there fast memory's misses go through libnx's exception handler (switch/melonds/melonds_switch.py).
    const bool translated = pk_nds_abi_translated();
    if (translated) LOGI("translated ABI (an x86 device): the JIT without fast memory");
    if (getenv("PK_NDS_INTERP"))
        args.JIT = std::nullopt;
    else
        args.JIT = JITArgs {32, true, true, !translated && getenv("PK_NDS_NOFASTMEM") == nullptr};
#else
    args.JIT = std::nullopt;
#endif
    ds->nds = new NDS(std::move(args), &ds->host);
    ds->nds->Reset();

    NDSCart::NDSCartArgs cartArgs;
    if (!save.empty()) {
        cartArgs.SRAM = std::make_unique<u8[]>(save.size());
        memcpy(cartArgs.SRAM.get(), save.data(), save.size());
        cartArgs.SRAMLength = (u32) save.size();
    }
    auto cart = NDSCart::ParseROM(std::move(rom), romLen, &ds->host, std::move(cartArgs));
    if (!cart) {
        LOGE("not a DS ROM melonDS can run");
        pk_ndsm_deinit();
        return false;
    }
    ds->nds->SetNDSCart(std::move(cart));
    ds->nds->Reset();
    pk_nds_firmware_language(*ds->nds, firmwareLanguage.load());
    ds->nds->SetupDirectBoot("rom.nds");
    // The 3D on melonDS's render thread, beside the emulation (HeartGold's overworld, headless: a quarter less time a
    // frame). From 2026-10-20 to 2026-11-09 it ran on the emulation thread: with fast-forward's frame skip, a frame
    // shown read 3D lines not drawn yet on the Thor (black from a row down). The cause was a render started for a
    // skipped frame (a state taken or loaded mid-skip, a restart, the thread switched on), whose line signals the next
    // frame took; the patch's SoftRenderer::EnableRenderThread starts none now, and RenderFrame drops any left over.
    static_cast<SoftRenderer&>(ds->nds->GPU.GetRenderer3D()).SetThreaded(true, ds->nds->GPU);
    setClock();
    setArm9Shift(boostShift());
    ds->nds->Start();
    ds->audio.resize(8192 * 2);
    {
        const auto* c = ds->nds->NDSCartSlot.GetCart();
        ds->field = pk_nds_field_game_rom(c->GetROM(), c->GetROMLength());
    }
    pk_nds_field_reset_wild();
    LOGI("DS up: save %u bytes, %d Hz", ds->nds->GetNDSSaveLength(), sampleRate);
    return true;
}

void pk_ndsm_deinit(void)
{
    crashFrames = 0;
    framesSinceStart = 0;
    badJumpLines = 0;
    if (!ds) return;
    if (ds->nds) {
        pk_nds_call_cancel(ds->nds, ds->field);
        pk_ndsm_flush_save();
        ds->flusher.shutdown();
        pk_nds_wide_set(nullptr, false);
        pk_nds_smooth_set(nullptr, false);
#ifdef PK_NDS_GL
        pk_nds_gl_end(ds->nds);
#endif
        pk_nds_music_end(true);
        ds->nds->Stop();
        delete ds->nds;
    }
    delete ds;
    ds = nullptr;
    touch.store(0);
    pk_nds_field_reset_wild();
}

bool pk_ndsm_active(void) { return ds != nullptr; }

const uint8_t* pk_ndsm_save_data(void)
{
    return ds && ds->nds ? ds->nds->GetNDSSave() : nullptr;
}

uint32_t pk_ndsm_save_length(void)
{
    return ds && ds->nds ? ds->nds->GetNDSSaveLength() : 0;
}

// melonDS's main RAM: the DS companion reads the save out of it (android's companion does the same).
const uint8_t* pk_ndsm_main_ram(void)
{
    return ds && ds->nds ? ds->nds->MainRAM : nullptr;
}

uint32_t pk_ndsm_main_ram_size(void)
{
    return ds && ds->nds ? ds->nds->MainRAMMask + 1 : 0;
}

void pk_ndsm_set_keys(uint32_t keys)
{
    if (ds) ds->keys = keys & 0xFFF;
}

void pk_ndsm_touch(bool down, int x, int y)
{
    u32 cx = x < 0 ? 0 : x > PK_NDS_W - 1 ? PK_NDS_W - 1 : x;
    u32 cy = y < 0 ? 0 : y > PK_NDS_H - 1 ? PK_NDS_H - 1 : y;
    touch.store((down ? 0x80000000u : 0u) | (cx << 8) | cy);
}

static uint32_t mainRead32(uint32_t addr);
static void mainWrite32(uint32_t addr, uint32_t v);

static constexpr int CAPTURE_GAP_FRAMES = 120;   // pk_nds_gpu_waits


static void runFrame(bool flushSave, bool releaseMemLock)
{
    if (!ds) return;
    NDS* nds = ds->nds;
    if (clockMoved.exchange(false)) setClock();
#ifdef PK_NDS_GL
    if (ds->scalePending) {
        ds->scalePending = false;
        pk_nds_wide_sync();
        ds->top.sync();   // changing renderers reallocates both software framebuffers
        pk_nds_gl_set_scale(nds, ds->scaleWant);
    }
    bool gpu = pk_nds_gl_scale() > 1;
    if (gpu) pk_nds_gl_begin_frame();
#else
    const bool gpu = false;
#endif
    nds->SetKeyMask(~ds->keys & 0xFFF);
    // L and R held together: the player blows into the microphone (pk_nds_platform.h).
    pkNdsSetBlowing((ds->keys & 0x300) == 0x300);
    u32 t = touch.load();
    if (t & 0x80000000u) nds->TouchScreen((u16) ((t >> 8) & 0xFF), (u16) (t & 0xFF));
    else nds->ReleaseScreen();
    // A frame no one will see (fast-forward shows one of each group) isn't drawn at all: no 2D lines, no 3D.
    // drawNext is a promise made a frame ahead (the 3D for this frame was started, or not, at the last one's line 215;
    // EXPAND's slices for it were drawn, or not, after the last one), and fast-forward can break it: SMART's 1x for a
    // menu, FF off, the refresh pacing dropping out all end a group part-way. A frame whose 3D was skipped can't be
    // shown - its 3D would be an older frame's and EXPAND's margins black (a flash) - so it's skipped too, and the
    // next one, drawn whole, is shown in its place.
    bool draw = ds->draw && !nds->GPU.SkippingFrame;
    bool drawNext = ds->drawNext || (ds->draw && !draw);
    ds->drawn = draw;
    nds->GPU.SkipDraw = !draw;
    nds->GPU.SkipDrawNext = !drawNext;
    // A game played on the lower screen (Conquest): that one is the main picture, and both are always drawn.
    const bool playsLower = pk_nds_plays_lower(ds->field);
    const int mainScreen = ds->mainPick.screen(ds->field);
    pk_nds_wide_main_lower(mainScreen != 0);
    pk_nds_wide_map_picture(mainScreen ? ds->field->mapPicture : 0);
    ds->top.beforeFrame(draw, nds->GPU.Framebuffer[nds->GPU.FrontBuffer ^ 1][0].get());
    // Skip Engine B scanline/sprite rendering when no bottom view is visible and we're in a steady lit scene.
    const bool needBottom = playsLower || pk::nds::needsBottom(ds->bottomNeeded, ds->fieldBits, pk_ndsm_fade(),
        nds->PowerControl9, nds->GPU.GPU2D_B.DispCnt);
    nds->GPU.SkipBottomDraw = !needBottom;
    // EXPAND: another area's map chunk keeps its props to itself for the frame (pk_nds_field_foreign_props)
    // Only from the field (the last frame's read): a battle or a menu app may have freed the map chunks.
    if (ds->wide && (ds->fieldBits & PK_NDS_FIELD_SCREEN) && !(ds->fieldBits & (PK_NDS_FIELD_MENU | PK_NDS_FIELD_BATTLE)))
        pk_nds_field_foreign_props(ds->field, mainRead32, mainWrite32, 1);
    // ...and the margins' ground fill (pk_nds_wide.cpp), tried on HeartGold / SoulSilver and Platinum only.
    pk_nds_wide_ground_fill(ds->field && ds->field->gen == 0);
    inFrame = true;
    badJumps = 0;
    nds->RunFrame();
    inFrame = false;
    crashFrames = badJumps || (nds->ARM9.CPSR & 0x1F) == CPU_MODE_ABORT ? crashFrames + 1 : 0;
    if (framesSinceStart <= START_FRAMES) framesSinceStart++;
    if (crashFrames == 1) crashedAtStart = framesSinceStart <= START_FRAMES;
    pk_nds_field_foreign_props(ds->field, mainRead32, mainWrite32, 0);
    int fb = nds->GPU.FrontBuffer;
    // GPU mode: the framebuffers hold the 2D lines for the compositor; the screens come from it (below).
    if (draw && !gpu) {
        if (playsLower) ds->top.drawOwn(nds->GPU.Framebuffer[fb][mainScreen].get());
        else ds->top.drawSoftware(nds->GPU.Framebuffer[fb][0].get());
        if (needBottom) convert(nds->GPU.Framebuffer[fb][mainScreen ^ 1].get(), ds->bottom);
    }
#ifdef PK_NDS_GL
    // A display capture of the 3D on the next frame (the game arms it in VBlank: two screens of 3D, motion blur) makes
    // the GPU path read the 3D back at its line 0 and wait for the GPU (GLRenderer::GetLine): pk_nds_gpu_waits.
    if (gpu) {
        u32 cc = nds->GPU.GPU2D_A.CaptureCnt;
        if ((cc & (1u << 31)) && ((cc >> 29) & 0x3) != 1) {
            ds->sinceCapture = 0;
            if (ds->captureRun < (1 << 20)) ds->captureRun++;
        } else {
            if (ds->sinceCapture < (1 << 20)) ds->sinceCapture++;
            if (ds->sinceCapture > CAPTURE_GAP_FRAMES) ds->captureRun = 0;
        }
    } else {
        ds->captureRun = 0;
        ds->sinceCapture = 1 << 20;
    }
#endif
    ds->fieldBits = pk_ndsm_field_bits();
    if (draw && playsLower)
        ds->mainPick.after(ds->field, ds->fieldBits, pk::nds::oneColour(ds->top.pixels), pk::nds::oneColour(ds->bottom));
    // BATTLE ZOOM moves from the next frame, a step a frame (about a quarter of a second).
    {
        const s32 want = zoomWanted();
        constexpr s32 step = 0x1000 * 20 / 1000;
        ds->zoomShown = std::abs(want - ds->zoomShown) <= step ? want : ds->zoomShown + (want > ds->zoomShown ? step : -step);
        nds->GPU.GPU3D.PkZoom = ds->zoomShown;
    }
    if (ds->field) pk_nds_helpers_tick(ds->field, &ds->helpers, mainRead32, mainWrite32, expWrite16);
    pk_nds_call_frame(nds, ds->field);
    pk_nds_call_hm_free_frame(nds, ds->field, ds->hmFree);
    if (ds->wide) {
        // The overworld only: the field map on screen with nothing over it (a text box keeps it) - or a battle that's
        // all 3D like it (Black's).
        bool inBattle = (ds->fieldBits & PK_NDS_FIELD_BATTLE) != 0;
        bool overworld = ((mainScreen || (ds->fieldBits & PK_NDS_FIELD_SCREEN)) && !(ds->fieldBits & (PK_NDS_FIELD_MENU | PK_NDS_FIELD_BATTLE))) ||
            (inBattle && pk_nds_battle_3d(ds->field));
        bool battle = inBattle && pk_nds_battle_margins(ds->field);
        pk_nds_wide_gpu_want(overworld || battle);
        pk_nds_wide_in_battle(inBattle);
        pk_nds_wide_frame(nds, gpu ? ds->topArgb : nds->GPU.Framebuffer[fb][mainScreen].get(), draw, overworld, drawNext, battle);
    }
    // Stage settled SRAM once while the core is quiescent, before releasing pk_ndsMemLock for post-frame work.
    std::string savePath;
    std::vector<uint8_t> saveBytes;
    bool enqueueSave = false;
    harvestBatteryResult();
    ds->slot2.frame();
    if (ds->battery.frameElapsed() && flushSave) {
        if (ds->battery.dirty()) {
            ds->battery.stage(nds->GetNDSSave(), nds->GetNDSSaveLength());
        }
        enqueueSave = ds->battery.takeForAsyncFlush(savePath, saveBytes);
    }
    // Release pk_ndsMemLock during audio read, GL compositing/present, topArgb swizzle, and async save handoff.
    const bool unlocked = releaseMemLock && memUnlockFn && memLockFn;
    if (unlocked) memUnlockFn();
    ds->audioFrames = nds->SPU.ReadOutput(ds->audio.data(), (int) ds->audio.size() / 2);
#ifdef __APPLE__
    if (!gpu) ds->presented = false;
#else
    ds->presented = false;
#endif
#ifdef PK_NDS_GL
    if (gpu && draw) {
        bool win = ds->wide && ds->winW > 0 && ds->winH > 0;
        // The top screen is read back every frame, EXPAND or not: the field read (a dark top screen), the frame
        // buffer, screenshots and the DS transition hold all read [top].
        ds->presented = pk_nds_gl_frame(nds, win ? ds->winX : 0, win ? ds->winY : 0, win ? ds->winW : PK_NDS_W,
            win ? ds->winH : PK_NDS_H, ds->top.pixels, needBottom ? ds->bottom : nullptr, mainScreen);
        // The copy as melonDS's own frames are (0xAARRGGBB), for EXPAND's checks on the next frame. convert() swaps
        // red and blue both ways. Only needed while EXPAND is on (pk_ndsm_wide_enable converts immediately on enable).
        if (ds->wide) convert(ds->top.pixels, ds->topArgb);
    }
#endif
    if (enqueueSave) ds->flusher.enqueue(std::move(savePath), std::move(saveBytes));
    if (unlocked) memLockFn();
}

void pk_ndsm_run_frame(void) { runFrame(true, true); }

void pk_nds_set_mem_lock(void (*lock)(void), void (*unlock)(void))
{
    memLockFn = lock;
    memUnlockFn = unlock;
}

uint32_t* pk_ndsm_top(void) { return ds ? ds->top.pixels : nullptr; }
uint32_t* pk_ndsm_bottom(void) { return ds ? ds->bottom : nullptr; }

bool pk_ndsm_set_top_out(uint32_t* dst, size_t capBytes)
{
    return ds && ds->top.bind(dst, capBytes);
}

bool pk_ndsm_used_top_out(void) { return ds && ds->top.usedOutput; }

void pk_ndsm_sync_top(void) { if (ds) ds->top.sync(); }

void pk_ndsm_set_bottom_needed(bool needed)
{
    if (ds) ds->bottomNeeded = needed;
}

int pk_ndsm_read_audio(int16_t* out, int maxFrames)
{
    if (!ds) return 0;
    int n = ds->audioFrames < maxFrames ? ds->audioFrames : maxFrames;
    memcpy(out, ds->audio.data(), (size_t) n * 2 * sizeof(s16));
    ds->audioFrames = 0;
    return n;
}

void pk_ndsm_set_audio_rate(double rate)
{
    // Output samples per emulated second = OutputSampleRate / skew.
    if (ds && rate > 0) ds->nds->SPU.SetOutputSkew(ds->sampleRate / rate);
}

int pk_ndsm_game_crashed(void) { return !ds || crashFrames < CRASH_FRAMES ? 0 : crashedAtStart ? 2 : 1; }

bool pk_ndsm_save_read_only(void) { return ds && ds->saveBlocked; }

bool pk_ndsm_flush_save(void)
{
    if (!ds) return false;
    // The async write (if any) lands first and its result is taken: it only settles the save if it wrote the bytes
    // staged now (BatterySave's generation), so a state's save staged by update() since then still gets written here.
    ds->flusher.waitIdle();
    harvestBatteryResult();
    if (ds->battery.inFlight()) return false;   // taken but never handed to the flusher: can't happen on one thread
    if (ds->battery.dirty() && ds->nds) {
        ds->battery.stage(ds->nds->GetNDSSave(), ds->nds->GetNDSSaveLength());
    }
    if (!ds->battery.pending()) return false;
    const bool alreadyFailed = ds->battery.failed();
    if (ds->battery.flush()) return true;
    if (!alreadyFailed) LOGE("can't commit the save %s", ds->battery.path.c_str());
    return false;
}

bool pk_ndsm_slot2_put(const uint8_t* rom, size_t romLen, const uint8_t* save, size_t saveLen)
{
    if (!ds) return false;
    auto cart = GBACart::ParseROM(rom, (u32) romLen, save, (u32) saveLen, &ds->host);
    if (!cart) {
        LOGE("Slot 2: not a GBA game melonDS can hold");
        return false;
    }
    ds->nds->SetGBACart(std::move(cart));
    ds->slot2.taken();
    return true;
}

bool pk_ndsm_slot2_in(void) { return ds && ds->nds->GetGBACart(); }

size_t pk_ndsm_slot2_save(uint8_t* out, size_t cap)
{
    if (!ds || !ds->slot2.ready()) return 0;
    harvestBatteryResult();
    if (ds->battery.pending() || ds->battery.path.empty() || ds->battery.readOnly || ds->saveBlocked) return 0;
    const u8* mem = ds->nds->GetGBASave();
    const u32 len = ds->nds->GetGBASaveLength();
    if (!mem || !len || len > cap) return 0;
    memcpy(out, mem, len);
    ds->slot2.taken();
    return len;
}

int pk_ndsm_finish_save(int maxFrames)
{
    if (!ds) return 0;
    int n = 0;
    u32 keys = ds->keys;
    u32 t = touch.exchange(0);
    ds->keys = 0;
    const auto start = std::chrono::steady_clock::now();
    while ((ds->battery.settling() || ds->slot2.settling()) && n < maxFrames && pk_nds_finish_save_in_time(start)) {
        runFrame(false, false);
        n++;
    }
    pk_ndsm_flush_save();
    ds->keys = keys;
    touch.store(t);
    return n;
}

// A state as its file holds it: the header (magic, version, the save's CRC and length), then melonDS's own.
static bool stateBytes(std::vector<u8>& out)
{
    if (!ds) return false;
    // Never serialize an armed hook into a savestate (or leave it pending past a state transaction).
    pk_nds_call_cancel(ds->nds, ds->field);
    Savestate st;
    pk_nds_wide_sync();
    // Rescale ARM9 timestamps to 1x for serialization without flushing the JIT block cache (no ARM9 code runs here).
    setArm9Shift(1, false);
    bool taken = ds->nds->DoSavestate(&st) && !st.Error;
    setArm9Shift(boostShift(), false);
    if (!taken) return false;
    st.Finish();
    const u8* save = ds->nds->GetNDSSave();
    u32 saveLen = ds->nds->GetNDSSaveLength();
    u32 header[4] = {STATE_MAGIC, STATE_VERSION, save ? saveCrc(save, saveLen) : 0, saveLen};
    out.resize(sizeof(header) + st.Length());
    memcpy(out.data(), header, sizeof(header));
    memcpy(out.data() + sizeof(header), st.Buffer(), st.Length());
    return true;
}

bool pk_ndsm_save_state(const char* path)
{
    if (!ds) return false;
    std::vector<u8> bytes;
    if (!stateBytes(bytes)) return false;
    FILE* f = fopen(path, "wb");
    if (!f) return false;
    bool ok = fwrite(bytes.data(), 1, bytes.size(), f) == bytes.size();
    ok = fclose(f) == 0 && ok;
    return ok;
}

size_t pk_ndsm_state_mem(uint8_t* out, size_t cap)
{
    if (!ds) return 0;
    std::vector<u8> bytes;
    if (!stateBytes(bytes)) return 0;
    if (out) {
        if (bytes.size() > cap) return 0;
        memcpy(out, bytes.data(), bytes.size());
    }
    return bytes.size();
}

// [keepSave]: the battery save the console holds now stays (a libretro frontend's state, REWIND, the quick menu's LOAD
// STATE: the frontend owns the save file); else the state's copy goes back, and to the file, as the app's states do.
static bool loadStateBytes(const u8* data, size_t len, bool keepSave)
{
    if (!data || len < 16) return false;
    u32 header[4];
    memcpy(header, data, sizeof(header));
    if (header[0] != STATE_MAGIC) return false;
    std::vector<u8> retainedBattery;
    if (keepSave) {
        if (const u8* mem = ds->nds->GetNDSSave()) retainedBattery.assign(mem, mem + ds->nds->GetNDSSaveLength());
    }
    const std::vector<u8> gbaSave = pk::nds::slot2Kept(*ds->nds);
    // melonDS's own length (its header's word at +8) over the bytes given: a libretro frontend hands back the size it
    // was told (retro_serialize_size), padded past the state, and melonDS refuses any other length.
    u32 melonLen = (u32) (len - 16);
    if (len >= 16 + 12) {
        u32 own;
        memcpy(&own, data + 16 + 8, sizeof(own));
        if (own >= 12 && own <= melonLen) melonLen = own;
    }
    Savestate st(const_cast<u8*>(data) + 16, melonLen, false);
    pk_nds_wide_sync();
    setArm9Shift(1);
    // The cart may report writes during state restoration. Keep the pending battery until the state is accepted.
    ds->top.sync();
    ds->top.usedOutput = false;
    ds->loadingState = true;
    const bool loaded = !st.Error && ds->nds->DoSavestate(&st) && !st.Error;
    setArm9Shift(boostShift());
    pk::nds::slot2Restore(*ds->nds, gbaSave);
    if (loaded && keepSave && !retainedBattery.empty()) {
        u8* mem = const_cast<u8*>(ds->nds->GetNDSSave());
        if (mem && retainedBattery.size() == ds->nds->GetNDSSaveLength()) {
            memcpy(mem, retainedBattery.data(), retainedBattery.size());
        } else {
            ds->nds->SetNDSSave(retainedBattery.data(), (u32) retainedBattery.size());
        }
    }
    ds->loadingState = false;
    if (!loaded) return false;
    pk_nds_call_disarm_loaded(ds->nds, ds->field);
    pk_nds_call_reset();
    pk_nds_field_reset_wild();
    crashFrames = 0;
    framesSinceStart = 0;
    if (!keepSave) {
        // The state put its save memory back: the file follows, as on the GBA.
        ds->battery.update(ds->nds->GetNDSSave(), ds->nds->GetNDSSaveLength());
        pk_ndsm_flush_save();
    }
    setClock();
    // The loaded scene, not the one left: its own view from the first frame, with no easing.
    ds->fieldBits = pk_ndsm_field_bits();
    ds->zoomShown = zoomWanted();
    ds->nds->GPU.GPU3D.PkZoom = ds->zoomShown;
    return true;
}

bool pk_ndsm_load_state_mem_keeping_save(const uint8_t* data, size_t len)
{
    return ds && loadStateBytes(data, len, true);
}

bool pk_ndsm_load_state(const char* path)
{
    if (!ds) return false;
    std::vector<u8> data;
    if (!readFile(path, data) || data.size() < 16) return false;
    if (!loadStateBytes(data.data(), data.size(), false)) {
        LOGE("loadstate failed: %s", path);
        return false;
    }
    return true;
}

int pk_ndsm_state_matches_save(const char* path)
{
    if (!ds) return -1;
    FILE* f = fopen(path, "rb");
    if (!f) return -1;
    u32 header[4];
    bool ok = fread(header, sizeof(header), 1, f) == 1;
    fclose(f);
    if (ok && (header[0] == PK_NDS_STATE_MAGIC_DSPERATE || header[0] == PK_NDS_STATE_MAGIC_BANANADS)) return 2;   // another core's: never loaded here
    if (!ok || header[0] != STATE_MAGIC || header[3] == 0) return -1;
    if (ds->battery.path.empty() || ds->battery.readOnly) return 1;
    std::vector<u8> file;
    readFile(ds->battery.path.c_str(), file);
    file.resize(header[3], 0xFF);   // flash the file hasn't got yet reads erased
    return saveCrc(file.data(), file.size()) == header[2] ? 1 : 0;
}

void pk_ndsm_read(uint32_t addr, uint8_t* dst, int len)
{
    if (!ds) {
        memset(dst, 0, (size_t) len);
        return;
    }
    NDS* nds = ds->nds;
    if (addr >= ROM_WINDOW) {
        auto* cart = nds->NDSCartSlot.GetCart();
        const u8* rom = cart ? cart->GetROM() : nullptr;
        u32 romLen = cart ? cart->GetROMLength() : 0;
        for (int i = 0; i < len; i++) {
            u32 off = addr - ROM_WINDOW + (u32) i;
            dst[i] = rom && off < romLen ? rom[off] : 0xFF;
        }
        return;
    }
    if ((addr & 0xFF000000u) == 0x02000000u) {
        // In runs up to the mirror's end (a sample copies all 4 MB: byte by byte it took ~4 ms on the RP6).
        u32 mask = nds->MainRAMMask;
        int done = 0;
        while (done < len) {
            u32 off = (addr + (u32) done) & mask;
            int n = (int) std::min<u32>(mask + 1 - off, (u32) (len - done));
            memcpy(dst + done, nds->MainRAM + off, (size_t) n);
            done += n;
        }
        return;
    }
    if (addr >= PK_NDS_HOOK_ADDR && (uint64_t) addr + (uint64_t) len <= 0x02000000ull) {
        for (int i = 0; i < len; i++)
            dst[i] = nds->ARM9.ITCM[(addr + (u32) i) & (ITCMPhysicalSize - 1)];
        return;
    }
    for (int i = 0; i < len; i++) dst[i] = nds->ARM9Read8(addr + (u32) i);
}

bool pk_ndsm_write(uint32_t addr, const uint8_t* src, int len)
{
    if (!ds || (addr & 0xFF000000u) != 0x02000000u || len <= 0) return false;
    for (int i = 0; i < len; i++) ds->nds->MainRAM[(addr + (u32) i) & ds->nds->MainRAMMask] = src[i];
    return true;
}

bool pk_ndsm_code_write(uint32_t addr, const uint8_t* src, int len)
{
    if (!ds || !src || len <= 0) return false;
    if ((addr & 0xFF000000u) == 0x02000000u) {
        for (int i = 0; i < len; i++) ds->nds->MainRAM[(addr + (u32) i) & ds->nds->MainRAMMask] = src[i];
#ifdef JIT_ENABLED
        for (u32 a = addr & ~3u; a < addr + (u32) len; a += 4)
            ds->nds->JIT.CheckAndInvalidate<0, ARMJIT_Memory::memregion_MainRAM>(a);
#endif
        return true;
    }
    if (addr >= PK_NDS_HOOK_ADDR && addr + (u32) len <= 0x02000000u) {
        pk_nds_call_itcm_write(ds->nds, addr, src, (u32) len);
        return true;
    }
    return false;
}

static uint32_t mainRead32(uint32_t addr)
{
    if ((addr & 0xFF000000u) != 0x02000000u) return 0;
    const u8* m = ds->nds->MainRAM;
    u32 mask = ds->nds->MainRAMMask;
    return (u32) m[addr & mask] | ((u32) m[(addr + 1) & mask] << 8) | ((u32) m[(addr + 2) & mask] << 16) |
        ((u32) m[(addr + 3) & mask] << 24);
}

static void mainWrite32(uint32_t addr, uint32_t v)
{
    if ((addr & 0xFF000000u) != 0x02000000u) return;
    u8* m = ds->nds->MainRAM;
    u32 mask = ds->nds->MainRAMMask;
    for (int i = 0; i < 4; i++) m[(addr + i) & mask] = (u8) (v >> (8 * i));
}

int pk_ndsm_field_bits(void)
{
    if (!ds || !ds->field) return 0;
    int bits = pk_nds_field_state(ds->field, mainRead32, mainWrite32, ds->wildOff);
    bits |= pk_nds_field_screen_touch(ds->field, bits, ds->nds->GPU.GPU2D_A.DispCnt);   // the intro's naming screen
    // The top screen blank and the touch screen showing something (the main menu's CONTINUE, a question asked down
    // there): the touch screen is what there is to see - off the overworld and battles (pk_nds_field_screen_bits).
    // EXPAND widens the map and the battles: a page of the game's over the whole screen (the title, its lists) ends at its sides.
    if ((bits & PK_NDS_FIELD_STAGE) && ds->wide && !pk_nds_wide_map_shown()) bits &= ~PK_NDS_FIELD_STAGE;
    bits = ds->top.screenBits(bits, ds->bottom);
    // A menu screen's closing fade (black after it was lit): keep the X menu it came from (pk_nds_field_keep_start_menu).
    if (!(bits & PK_NDS_FIELD_MENU)) ds->menuLitFrames = 0;
    else if (!(bits & PK_NDS_FIELD_DARK_TOP) || !(bits & PK_NDS_FIELD_DARK_BOTTOM)) ds->menuLitFrames++;
    else if (ds->keepStartMenu && ds->menuLitFrames > 0) pk_nds_field_keep_start_menu(ds->field, mainRead32, mainWrite32);
    if ((bits & PK_NDS_FIELD_TEXT) && !pk_nds_bg3_tiles(ds->nds, ds->field->textBg ? ds->field->textBg : 3)) bits &= ~PK_NDS_FIELD_TEXT;
    if ((bits & PK_NDS_FIELD_BATTLE) && pk_nds_battle_command(ds->field, mainRead32) == pk_nds_battle_selecting(ds->field))
        bits |= PK_NDS_FIELD_BATTLE_INPUT;
    return bits;
}

int pk_ndsm_bgm(void)
{
    if (!ds || !ds->field || !ds->field->currentBgm) return -1;
    // Gen 5: a stack of songs (a battle's over the field's), the playing one at its depth.
    u32 depth = ds->field->bgmDepth ? mainRead32(ds->field->bgmDepth) : 0;
    if (depth > 7) return -1;
    if (pk_nds_music_streamed(ds->nds)) return -1;   // the copy can't play it: SPED-UP, as a cart with no song mapped
    return (int) (mainRead32(ds->field->currentBgm + 0x1C * depth) & 0xFFFF);
}

int pk_ndsm_bgm_state(void)
{
    return ds && ds->field ? pk_nds_bgm_settle(ds->field, mainRead32) : 0x7F00;
}

bool pk_ndsm_music_start(void)
{
    if (!ds) return false;
    // (Copied at the DS's own clock, as a state is: the copy runs at it.)
    setArm9Shift(1);
    bool ok = pk_nds_music_begin(ds->nds, ds->sampleRate);
    setArm9Shift(boostShift());
    return ok;
}

int pk_ndsm_music_read(int16_t* out, int maxFrames) { return ds ? pk_nds_music_frame(out, maxFrames) : 0; }

void pk_ndsm_music_fade_out(int frames) { pk_nds_music_fade(frames); }

void pk_ndsm_music_stop(void) { pk_nds_music_end(); }

int pk_ndsm_action(int action, const uint32_t args[4])
{
    return ds ? pk_nds_call_action(ds->nds, ds->field, action, args) : 0;
}

void pk_ndsm_item5_effect(const uint32_t effect[6])
{
    pk_nds_call_item5_effect({effect[0], effect[1], effect[2], effect[3], effect[4], effect[5]});
}

bool pk_ndsm_action_results(int seq, uint32_t* out)
{
    return pk_nds_call_results(seq, out);
}

int pk_ndsm_action_status(int seq)
{
    return pk_nds_call_status(seq);
}

void pk_ndsm_action_cancel(void)
{
    if (ds) pk_nds_call_cancel(ds->nds, ds->field);
    else pk_nds_call_reset();
}

void pk_ndsm_set_wild_off(bool off)
{
    if (ds) ds->wildOff = off;
}

void pk_ndsm_set_hm_free(bool on)
{
    if (ds) ds->hmFree = on;
}

void pk_ndsm_set_keep_start_menu(bool on)
{
    if (ds) ds->keepStartMenu = on;
}

static void expWrite16(uint32_t a, uint16_t v)
{
    ds->nds->MainRAM[a & ds->nds->MainRAMMask] = (u8) v;
    ds->nds->MainRAM[(a + 1) & ds->nds->MainRAMMask] = (u8) (v >> 8);
#ifdef JIT_ENABLED
    ds->nds->JIT.CheckAndInvalidate<0, ARMJIT_Memory::memregion_MainRAM>(a & ~3u);   // the JIT's copy of that code goes with it
#endif
}

// The code-patch helpers (pk_nds_helpers_tick, after every frame): what each is set to.
void pk_ndsm_set_exp_share(int mode, uint32_t mask)
{
    if (ds) { ds->helpers.expShare = mode; ds->helpers.expMask = mask; }
}

void pk_ndsm_set_level_cap(int level)
{
    if (ds) ds->helpers.levelCap = level;
}

void pk_ndsm_set_always_catch(bool on)
{
    if (ds) ds->helpers.alwaysCatch = on;
}

void pk_ndsm_set_low_hp_quiet(bool on)
{
    if (ds) ds->helpers.lowHpQuiet = on;
}

void pk_ndsm_set_easy_fishing(bool on)
{
    if (ds) ds->helpers.easyFishing = on;
}

void pk_ndsm_set_field_poison_quiet(bool on)
{
    if (ds) ds->helpers.fieldPoisonQuiet = on;
}

void pk_ndsm_set_clock_offset(int64_t seconds)
{
    clockOffset.store(seconds);
    clockMoved.store(true);
}

void pk_ndsm_set_smooth(bool on)
{
    if (!ds || !ds->nds || ds->smooth == on) return;
    ds->smooth = on;
    pk_nds_smooth_set(on ? ds->nds : nullptr, on);
}

void pk_ndsm_set_battle_zoom(int percent)
{
    if (!ds) return;
    ds->battleZoom = std::clamp(percent, 100, 200);
}

void pk_ndsm_set_cpu_boost(bool on)
{
    if (!ds || ds->cpuBoost == on) return;
    ds->cpuBoost = on;
    setArm9Shift(boostShift());
}

int pk_nds_set_kit_port(int base, const char code[4], int revision, const uint32_t* words, int count)
{
    int ok = pk_nds_field_set_kit(base, code, revision, words, count);
#ifdef PK_NDS_MULTI_CORE
    pk_ndsb_set_kit_port(ok ? base : 0, code, revision, words, count);   // BananaDS's own copy of the field read
#endif
    return ok;
}

void pk_nds_set_kit_arm9(uint32_t size, uint32_t offset)
{
    pk_nds_field_set_kit_arm9(size, offset);
#ifdef PK_NDS_MULTI_CORE
    pk_ndsb_set_kit_arm9(size, offset);   // BananaDS's own copy of the field read
#endif
}

void pk_nds_keep_itcm(uint32_t addr, const uint8_t* bytes, uint32_t len)
{
    pk_nds_call_keep_itcm(addr, bytes, len);
}

void pk_nds_main_first(bool on)
{
    pk_nds_field_main_first(on);
#ifdef PK_NDS_MULTI_CORE
    pk_ndsb_main_first(on);   // BananaDS's own copy of the field read
#endif
}

void pk_nds_set_wild_rates(const int32_t* triples, int n)
{
    pk_nds_field_set_rates(triples, n);
#ifdef PK_NDS_MULTI_CORE
    pk_ndsb_set_wild_rates(triples, n);   // BananaDS's own copy of the field read
#endif
}

// WILD PIN: data, not code, held by the shared field read (pk_nds_field.cpp), so every core takes it the same way:
// DSperate's glue shares these statics, BananaDS's library its own copy (pk_ndsb_set_wild_pin).
void pk_ndsm_set_wild_pin(int zone, int first, int count, const uint32_t* orig, int species, int min, int max)
{
    pk_nds_field_set_wild_pin(zone, first, count, orig, species, min, max);
}

void pk_ndsm_set_wild_pin_writes(int map, const uint32_t* triples, int n)
{
    pk_nds_field_set_wild_pin_writes(map, triples, n);
}

int pk_ndsm_wild_pin_state(void)
{
    return pk_nds_field_wild_pin_state();
}

void pk_nds_set_other_version(const int32_t* quads, int n, int on)
{
    // melonDS's and DSperate's field read (one copy): BananaDS keeps its own copy, which doesn't take it (yet).
    pk_nds_field_set_other_version(quads, n, on);
}

int pk_ndsm_set_cheats(const uint32_t* words, int nWords, const int32_t* lengths, int nCheats)
{
    if (!ds) return -1;
    std::vector<ARCode> codes;
    int at = 0;
    for (int i = 0; i < nCheats; i++) {
        int len = lengths[i];
        if (len <= 0 || (len & 1) || at + len > nWords) break;   // whole lines only (Cheats.kt never sends less)
        ARCode c{};
        c.Parent = nullptr;
        c.Enabled = true;
        c.Code.assign(words + at, words + at + len);
        at += len;
        codes.push_back(std::move(c));
    }
    int n = (int) codes.size();
    ds->nds->AREngine.Cheats = std::move(codes);
    return n;
}

void pk_ndsm_set_draw(bool draw, bool drawNext)
{
    if (!ds) return;
    ds->draw = draw;
    ds->drawNext = drawNext;
}

bool pk_ndsm_frame_drawn(void) { return ds && ds->drawn; }

void pk_ndsm_wide_enable(bool on)
{
    if (!ds || ds->wide == on) return;
    ds->wide = on;
#ifdef PK_NDS_GL
    if (on && pk_nds_gl_scale() > 1) convert(ds->top.pixels, ds->topArgb);
#endif
    pk_nds_wide_set(ds->nds, on);
}

bool pk_ndsm_wide_draw(uint32_t* out, int x, int y, int w, int h)
{
    if (!ds || !ds->wide) return false;
    pk_nds_wide_view(out, x, y, w, h);
    return true;
}

void pk_ndsm_wide_window(int x, int y, int w, int h)
{
    pk_nds_wide_need(-x, x + w - PK_NDS_W, -y, y + h - PK_NDS_H);
    if (!ds) return;
    ds->winX = x;
    ds->winY = y;
    ds->winW = w;
    ds->winH = h;
}

void pk_ndsm_set_scale(int scale)
{
#ifdef PK_NDS_GL
    if (!ds) return;
    ds->scaleWant = scale;
    ds->scalePending = true;
#else
    (void) scale;
#endif
}

int pk_ndsm_scale(void)
{
#ifdef PK_NDS_GL
    return ds ? pk_nds_gl_scale() : 1;
#else
    return 1;
#endif
}

// A run of frames that capture the 3D on the GPU path: from CAPTURE_RUN_FRAMES of them (one transition's capture
// doesn't count) until CAPTURE_GAP_FRAMES go by without one.
static constexpr int CAPTURE_RUN_FRAMES = 30;

void pk_nds_describe_picture(char* out, int cap)
{
    if (cap > 0) out[0] = 0;
#ifdef PK_NDS_GL
    if (ds && pk_nds_gl_scale() > 1) pk_nds_gl_describe(ds->nds, out, cap);
#endif
}

bool pk_nds_gpu_waits(void)
{
#ifdef PK_NDS_GL
    return ds && pk_nds_gl_scale() > 1 && ds->captureRun >= CAPTURE_RUN_FRAMES && ds->sinceCapture <= CAPTURE_GAP_FRAMES;
#else
    return false;
#endif
}

int pk_nds_gpu_supported(void)
{
#ifdef PK_NDS_GL
    return pk_nds_gl_supported();
#else
    return 0;
#endif
}

bool pk_ndsm_presented(void) { return ds && ds->presented; }

bool pk_ndsm_gpu_frame_info(int64_t timestamp, int32_t out[6])
{
#ifdef PK_NDS_GL
    return pk_nds_gl_frame_info(timestamp, out);
#else
    (void) timestamp;
    (void) out;
    return false;
#endif
}

#ifdef __ANDROID__
void pk_nds_set_window(ANativeWindow* window)
{
#ifdef PK_NDS_MULTI_CORE
    if (window) ANativeWindow_acquire(window);   // a reference for BananaDS's too
    pk_ndsb_set_window(window);
#endif
#ifdef PK_NDS_GL
    pk_nds_gl_set_window(window);
#else
    if (window) ANativeWindow_release(window);
#endif
}
#endif

#ifdef __APPLE__
void* pk_nds_iosurface_acquire(int32_t out[6], int64_t* outToken, void** outSharedEvent, uint64_t* outSignalValue)
{
#ifdef PK_NDS_GL
    if (ds && ds->presented) return pk_nds_gl_iosurface_acquire(out, outToken, outSharedEvent, outSignalValue);
#else
    (void) out;
    (void) outToken;
#endif
    if (outSharedEvent) *outSharedEvent = nullptr;
    if (outSignalValue) *outSignalValue = 0;
    return nullptr;
}

void pk_nds_iosurface_release(int64_t token)
{
#ifdef PK_NDS_GL
    pk_nds_gl_iosurface_release(token);
#else
    (void) token;
#endif
}

void pk_nds_gpu_disable(void)
{
#ifdef PK_NDS_GL
    if (!ds) return;
    ds->scaleWant = 1;
    ds->scalePending = false;
    ds->presented = false;
    ds->top.sync();
    pk_nds_gl_disable(ds->nds);
#endif
}
#endif

int pk_ndsm_wide_scene(void)
{
    // WideCamera.SCENE_FIELD 0, _TEXT 1, _OFF 4, _FADE 5, _MENU 6
    int b = ds ? ds->fieldBits : 0;
    if (b & PK_NDS_FIELD_BATTLE) return 4;
    // The top screen faded all the way to black or white (master brightness, mode 1 / 2 at 16): between two maps (a
    // door, a warp - the field process stops meanwhile) or two screens. Decides nothing: the zoom holds through it.
    u32 mb = ds ? ds->nds->GPU.GPU2D_A.MasterBrightness : 0;
    if ((mb >> 14) == 1 || (mb >> 14) == 2) {
        if ((mb & 0x1F) >= 16) return 5;
    }
    if (b & PK_NDS_FIELD_MENU) return 6;
    if (!(b & (PK_NDS_FIELD_SCREEN | PK_NDS_FIELD_STAGE))) return 4;
    return (b & PK_NDS_FIELD_TEXT) ? 1 : 0;
}

static int fadeFactor(u16 mb)
{
    const int mode = mb >> 14, k = mb & 0x1F;
    return (mode == 1 || mode == 2) ? (k > 16 ? 16 : k) : 0;
}

int pk_ndsm_fade(void)
{
    if (!ds) return 0;
    return fadeFactor(ds->nds->GPU.GPU2D_A.MasterBrightness) | (fadeFactor(ds->nds->GPU.GPU2D_B.MasterBrightness) << 8);
}

bool pk_ndsm_rom_code(char out[5])
{
    if (!ds) return false;
    auto* cart = ds->nds->NDSCartSlot.GetCart();
    if (!cart) return false;
    pk_nds_cart_code(cart->GetROM(), cart->GetROMLength(), out);
    return true;
}

int pk_ndsm_rom_revision(void)
{
    auto* cart = ds ? ds->nds->NDSCartSlot.GetCart() : nullptr;
    return cart ? cart->GetHeader().ROMVersion : -1;
}

uint32_t pk_ndsm_rom_size(void)
{
    auto* cart = ds ? ds->nds->NDSCartSlot.GetCart() : nullptr;
    return cart ? cart->GetROMLength() : 0;
}

bool pk_nds_rom_is_mmap(void)
{
    return ds != nullptr && ds->romIsMmap;
}

const uint8_t* pk_ndsm_dtcm(void)
{
    return ds ? ds->nds->ARM9.DTCM : nullptr;
}

} // extern "C"
