// The app's second Nintendo DS core: DSperate (third_party/dsperate, GPL-3.0-or-later), as pk_ndsd_* behind pk_nds.h
// (pk_nds_core.cpp hands it the calls while it runs; pk_nds_cores.h). For devices too slow for melonDS: its
// recompilers (AArch64, and ARMv7, where melonDS has none), fast memory, the 3D on worker threads and idle-loop
// skipping. See pk_nds.h for who calls what.
//
// What it does as melonDS does (pk_nds.cpp): the screens as RGBA, the audio resampled to the engine's rate, the save
// written once the game's writes have been quiet for SAVE_QUIET_FRAMES, states behind our header carrying the save's
// CRC32 (pk_nds_state_matches_save), the field read (pk_nds_field.cpp, RAM only, as on the Linux port). What it
// doesn't have yet, all melonDS internals: EXPAND (pk_nds_wide), DS RESOLUTION (pk_nds_gl), the game's own functions
// (pk_nds_call: PC / FLY), DS CPU BOOST - those calls do nothing here and report off; the settings grey them out.
// STEADY music is here, its own way: a second DSperate from the game's state, its ARM9 stopped (pk_ndsd_music_start).
// The code helpers (EXP SHARE ... REUSABLE TMS, NO HMS NEEDED's hooks) are here too: they write the game's code through
// ds::mem::store_code (codeWrite), which tells the JIT to drop what it compiled from those bytes.
//
// States are DSperate's own format and never cross cores: a melonDS state isn't loaded here (2 from
// pk_nds_state_matches_save, so a resume boots from the save file instead), nor this core's there. A state is loaded
// into a second console first: DSperate leaves a machine unusable after a failed load, and the running game mustn't be.

#include "dsperate_android.h"   // first: bionic's PAGE_SIZE macro would break DSperate's headers

#include "pk_nds_cores.h"
#include "pk_nds_field.h"
#include "pk_nds_music_stream.h"
#include "pk_nds_call_memory.h"

#include "core/nds.h"
#include "core/state/state.h"
#include "core/cpu/jit/jit.h"

#include <android/log.h>
#include <unistd.h>
#if defined(__aarch64__) || defined(__ARM_NEON)
#include <arm_neon.h>
#endif

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <memory>
#include <new>
#include <string>
#include <vector>

#include <zlib.h>

#define LOG_TAG "pokedaisy/nds"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

#if defined(__ANDROID__) && __ANDROID_API__ < 28
// dsperate_android.h: DSperate's buffers come from aligned_alloc (API 28) and go back through free().
extern "C" __attribute__((visibility("hidden"))) void* aligned_alloc(size_t alignment, size_t size)
{
    void* p = nullptr;
    if (alignment < sizeof(void*)) alignment = sizeof(void*);
    return posix_memalign(&p, alignment, size) == 0 ? p : nullptr;
}
#endif

using ds::u8;
using ds::u16;
using ds::u32;
using ds::s16;

namespace {

constexpr int SAVE_QUIET_FRAMES = 30;
constexpr size_t BOUNDLESS_SAVE = 0x100000;
constexpr u32 STATE_MAGIC = PK_NDS_STATE_MAGIC_DSPERATE;
constexpr u32 STATE_VERSION = 1;
constexpr u32 ROM_WINDOW = 0x08000000; // pk_nds_read: the cart's ROM file from here
constexpr u32 MAIN_RAM = 0x02000000;

struct Ds {
    std::unique_ptr<ds::NDS> nds;
    bool jit = false;                        // the recompiler is attached to nds
    std::string romPath, savePath;
    bool saveReadOnly = false;
    u32 saveWrites = 0;                      // the chip's write count when last seen (Cart::sram_writes)
    int saveQuiet = 0;                       // frames since the game last wrote its save
    u32 keys = 0;
    u32 top[PK_NDS_W * PK_NDS_H] {};
    u32 bottom[PK_NDS_W * PK_NDS_H] {};
    // Audio: DSperate's mixer runs at ~32728 Hz (its output_rate_hz); the engine wants [rate] a second.
    std::vector<s16> in;                     // stereo frames taken from the SPU, not yet resampled
    size_t inHead = 0;                       // read offset into `in` (avoids O(N) erase(begin) every frame)
    std::vector<s16> audio;                  // the last frame's, resampled
    int audioFrames = 0;
    double rate = 48000;                     // output frames per emulated second (pk_nds_set_audio_rate)
    double pos = 0;                          // the next output frame's place in `in`, in input frames
    const PkNdsFieldGame* field = nullptr;   // the field read's table entry for this cart, if any
    int fieldBits = 0;
    bool wildOff = false;
    bool keepStartMenu = false;
    int menuLitFrames = 0;
    bool draw = true, drawNext = true;       // pk_nds_set_draw
    bool drawn = true;                       // pk_nds_frame_drawn
    std::vector<ds::cheat::Code> cheats;     // what pk_nds_set_cheats gave (a loaded state's console gets them too)
    PkNdsHelpers helpers {};                 // the code-patch helpers (pk_nds_helpers_tick), as on melonDS
    bool hmFree = false;                     // NO HMS NEEDED (pk_nds_call_hm_free: its hooks in or out)
};

Ds* d = nullptr;

// STEADY music (pk_nds_music.cpp's way, on DSperate): a second console loaded from the game's state with its ARM9
// stopped for good, so the ARM7's sound driver plays the song on at 1x by itself while the game runs fast. Booted once a
// game (the ROM is mapped, not read: the second console costs little memory) and kept for the next song.
struct Music {
    std::unique_ptr<ds::NDS> nds;
    bool playing = false;
    std::vector<s16> in;                     // as Ds::in / Ds::pos, for its own SPU
    size_t inHead = 0;
    double pos = 0;
    float gain = 1.f, gainStep = 0.f;        // pk_ndsd_music_fade_out: down by gainStep a frame
};

Music music;

// The stylus, from any thread: bit 31 = down, x in bits 8-15, y in bits 0-7 (as pk_nds.cpp).
std::atomic<u32> touch {0};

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

u32 crcOf(const u8* data, size_t len) { return (u32) crc32(0, data, (uInt) len); }

// The console's language for the next boot's firmware (pk_ndsd_set_language; -1 = DSperate's own, English).
std::atomic<int> firmwareLanguage {-1};

// A console with the ROM in, booted straight into the game (FreeBIOS, generated firmware: no BIOS / firmware files).
// The firmware carries the player's language: Mystery Dungeon's European carts read it from the chip.
std::unique_ptr<ds::NDS> bootOrThrow(const std::string& rom)
{
    auto nds = std::make_unique<ds::NDS>();
    std::string err;
    ds::bios::UserSettings user;
    const int lang = firmwareLanguage.load();
    if (lang >= 0 && lang <= 5) user.language = (u8) lang;
    if (!nds->load_bios("", "", "", user, &err)) {
        LOGE("DSperate: no BIOS (%s)", err.c_str());
        return nullptr;
    }
    if (!nds->load_rom(rom)) {
        LOGE("DSperate: can't load the ROM (%s)", nds->rom_error.c_str());
        return nullptr;
    }
    nds->setup_direct_boot();
    nds->io.start_rtc_clock();   // the device's clock (the games' day / night, berries)
    return nds;
}

// As [bootOrThrow], null when there's no memory for it ([noMemory] says so). DSperate reads a cart it can't map into the
// heap instead, which a 32-bit process already holding a 512 MB one hasn't got either: the app died of a bad_alloc on a
// resume, LOAD STATE or the first fast-forwarded song (Boundless Black 2 on armeabi-v7a, Crashlytics 1.7.0 - 1.7.1).
std::unique_ptr<ds::NDS> boot(const std::string& rom, bool* noMemory = nullptr)
{
    try {
        return bootOrThrow(rom);
    } catch (const std::bad_alloc&) {
        LOGE("DSperate: no memory for the ROM");
        if (noMemory) *noMemory = true;
        return nullptr;
    }
}

bool attachJit(ds::NDS& nds)
{
#if DSPERATE_JIT
    if (ds::jit::attach(nds, true, true)) return true;
    LOGE("DSperate: the recompiler didn't attach; interpreting");
#endif
    return false;
}

void detachJit()
{
#if DSPERATE_JIT
    if (d->jit) ds::jit::detach(*d->nds);
#endif
    d->jit = false;
}

// DSperate draws 0xAARRGGBB words; the screen (EmulatorView) uploads RGBA bytes, i.e. 0xAABBGGRR words.
void convert(const u32* src, u32* dst)
{
    constexpr int count = PK_NDS_W * PK_NDS_H;
    int i = 0;
#if defined(__aarch64__) || defined(__ARM_NEON)
    const uint8_t* s = reinterpret_cast<const uint8_t*>(src);
    uint8_t* out = reinterpret_cast<uint8_t*>(dst);
    const uint8x16_t ff = vdupq_n_u8(0xFF);
    for (; i + 16 <= count; i += 16) {
        uint8x16x4_t px = vld4q_u8(s + i * 4);
        uint8x16_t b = px.val[0];
        px.val[0] = px.val[2];
        px.val[2] = b;
        px.val[3] = ff;
        vst4q_u8(out + i * 4, px);
    }
#endif
    for (; i < count; i++) {
        u32 p = src[i];
        dst[i] = 0xFF000000u | ((p & 0xFF) << 16) | (p & 0xFF00) | ((p >> 16) & 0xFF);
    }
}

bool writeSaveFile()
{
    auto& s = d->nds->cart->sram();
    if (d->savePath.empty() || d->saveReadOnly || s.empty()) return false;
    FILE* f = fopen(d->savePath.c_str(), "wb");
    if (!f) {
        LOGE("can't write the save %s", d->savePath.c_str());
        return false;
    }
    bool ok = fwrite(s.data(), 1, s.size(), f) == s.size();
    ok = fflush(f) == 0 && ok;
    fclose(f);
    return ok;
}

// [spu]'s frames since the last call, resampled (linearly) to [rate] a second into [out] (at most [cap] stereo frames);
// [in] / [inHead] / [pos] carry what's left over between calls. Returns the frames written.
int resample(ds::spu::Spu& spu, std::vector<s16>& in, size_t& inHead, double& pos, double rate, s16* out, int cap)
{
    s16 chunk[2048];
    size_t n;
    while ((n = spu.take(chunk, 1024)) > 0) in.insert(in.end(), chunk, chunk + n * 2);
    const size_t have = (in.size() - inHead) / 2;
    const s16* base = in.data() + inHead;
    const double step = spu.output_rate_hz() / rate;
    int got = 0;
    while (got < cap && pos + 1 < (double) have) {
        size_t i = (size_t) pos;
        int64_t frac = (int64_t) ((pos - (double) i) * 65536.0 + 0.5);
        int32_t a0 = base[i * 2], b0 = base[(i + 1) * 2];
        int32_t a1 = base[i * 2 + 1], b1 = base[(i + 1) * 2 + 1];
        out[got * 2]     = (s16) (a0 + (((int64_t) (b0 - a0) * frac + 32768) >> 16));
        out[got * 2 + 1] = (s16) (a1 + (((int64_t) (b1 - a1) * frac + 32768) >> 16));
        got++;
        pos += step;
    }
    // Keep from the frame the next output frame starts at (it and the one after are what it mixes).
    size_t used = std::min((size_t) pos, have);
    inHead += used * 2;
    pos -= (double) used;
    if (inHead >= in.size()) {
        in.clear();
        inHead = 0;
    } else if (inHead >= 4096) {
        size_t rem = in.size() - inHead;
        std::memmove(in.data(), in.data() + inHead, rem * sizeof(s16));
        in.resize(rem);
        inHead = 0;
    }
    return got;
}

// The game's SPU frames since the last call, resampled to d->rate a second into d->audio.
void takeAudio()
{
    d->audioFrames = resample(d->nds->spu, d->in, d->inHead, d->pos, d->rate, d->audio.data(), (int) d->audio.size() / 2);
}

u32 mainRead32(u32 addr)
{
    if ((addr & 0xFF000000u) != MAIN_RAM) return 0;
    const u8* m = d->nds->bus.main_ram.get();
    const u32 mask = d->nds->bus.main_ram_size() - 1;
    return (u32) m[addr & mask] | ((u32) m[(addr + 1) & mask] << 8) | ((u32) m[(addr + 2) & mask] << 16) |
        ((u32) m[(addr + 3) & mask] << 24);
}

void mainWrite32(u32 addr, u32 v)
{
    if ((addr & 0xFF000000u) != MAIN_RAM) return;
    u8* m = d->nds->bus.main_ram.get();
    const u32 mask = d->nds->bus.main_ram_size() - 1;
    for (int i = 0; i < 4; i++) m[(addr + i) & mask] = (u8) (v >> (8 * i));
}

// Code in main RAM or the ITCM written from outside the game (the helpers' patches, INSTANT TEXT's routine, NO HMS NEEDED's
// hooks): through DSperate's own store for code (mem::store_code), which tells the recompiler to drop its translations of
// those bytes (an unchanged value is no write at all). With no recompiler attached (the interpreter) it's a plain write.
u8* hostOf(u32 addr)
{
    ds::mem::Bus& bus = d->nds->bus;
    if ((addr & 0xFF000000u) == MAIN_RAM) return bus.main_ram.get() + (addr & (bus.main_ram_size() - 1));
    if (addr < MAIN_RAM) return bus.itcm.get() + (addr & (ds::mem::Bus::ITCM_SIZE - 1));   // the ITCM, mirrored below main RAM
    return nullptr;
}

void codeWrite(u32 addr, const void* src, u32 len)
{
    // A store never crosses a DSperate page (2 KB) the hook can't see: one call a byte run within each.
    const u8* b = static_cast<const u8*>(src);
    while (len > 0) {
        u8* host = hostOf(addr);
        if (!host) return;
        const u32 room = ds::mem::PAGE_SIZE - (addr & (ds::mem::PAGE_SIZE - 1));
        const u32 n = std::min(len, room);
        ds::mem::store_code(host, b, n);
        addr += n; b += n; len -= n;
    }
}

void codeWrite16(u32 addr, u16 v)
{
    const u8 b[2] = {(u8) v, (u8) (v >> 8)};
    codeWrite(addr, b, 2);
}

// pk_nds_call.cpp's view of this console (NO HMS NEEDED's hooks, INSTANT TEXT's ITCM routine): every write as code.
PkNdsCallMemory callMemory()
{
    return {
        nullptr,
        [](void*, u32 addr) { return mainRead32(addr); },
        [](void*, u32 addr, u32 v) {
            const u8 b[4] = {(u8) v, (u8) (v >> 8), (u8) (v >> 16), (u8) (v >> 24)};
            if ((addr & 0xFF000000u) == MAIN_RAM) codeWrite(addr, b, 4);
        },
        [](void*, u32 addr, void* dst, u32 len) {
            u8* out = static_cast<u8*>(dst);
            for (u32 i = 0; i < len; i++) {
                const u8* h = hostOf((addr + i) & 0x01FFFFFFu);
                out[i] = h ? *h : 0;
            }
        },
        [](void*, u32 addr, const void* src, u32 len) { codeWrite(addr & 0x01FFFFFFu, src, len); },
    };
}

// A screen of one colour (pk_nds.cpp's oneColour): black between scenes, or a top screen with nothing on it.
bool oneColour(const u32* px)
{
    const u32 first = px[0] & 0xFFFFFF;
    for (int gy = 0; gy < 12; gy++)
        for (int gx = 0; gx < 16; gx++)
            if ((px[(gy * PK_NDS_H / 12 + PK_NDS_H / 24) * PK_NDS_W + gx * PK_NDS_W / 16 + PK_NDS_W / 32] & 0xFFFFFF) != first) return false;
    return true;
}

// pk_nds_field_gpu.cpp's pk_nds_bg3_tiles on DSperate: the tiles engine A's BG [bg] has on screen (0 = off or none).
int bgTiles(int bg)
{
    ds::NDS& n = *d->nds;
    const u32 disp = n.gpu.engine[0].dispcnt();
    if (!(disp & (1u << (8 + bg)))) return 0;
    if (bg == 3 && (disp & 7) > 1) return 0;
    if (bg == 2 && (disp & 7) > 3) return 0;
    const u16 cnt = (u16) n.gpu.reg_read(0x04000008u + (u32) bg * 2, 16);
    const u32 base = 0x06000000u + ((disp >> 27) & 7) * 0x10000 + ((cnt >> 8) & 0x1F) * 0x800;
    int count = 0;
    for (u32 i = 0; i < 32 * 24; i++)
        if (n.bus.dma_read16(ds::Cpu::ARM9, base + i * 2) & 0x3FF) count++;
    return count;
}

int fadeFactor(u16 mb)
{
    const int mode = mb >> 14, k = mb & 0x1F;
    return (mode == 1 || mode == 2) ? (k > 16 ? 16 : k) : 0;
}

void setCheats(ds::NDS& nds)
{
    nds.cheats.codes = d->cheats;
    nds.cheats.forget_writes();
}

// The sound unit's channels, which DSperate keeps to itself (a sample's address can't be read back from the registers).
// An explicit instantiation may name a private member, so the submodule stays as it is.
template <auto Member> struct SpuChannels {
    friend auto& spuChannels(ds::spu::Spu& spu) { return spu.*Member; }
};
template struct SpuChannels<&ds::spu::Spu::ch_>;
auto& spuChannels(ds::spu::Spu& spu);

bool songStreamed(ds::NDS& n)
{
    static PkNdsStreamWatch watch;   // emu thread
    PkNdsLoopChannel now[16];
    for (int i = 0; i < 16; i++) {
        const auto& c = spuChannels(n.spu)[i];
        now[i] = {c.cnt, c.src, c.loop + c.len};
    }
    uint32_t capture[2];
    for (int i = 0; i < 2; i++) capture[i] = n.spu.read(0x04000508 + i, 1) & 0x80 ? n.spu.read(0x04000510 + i * 8, 4) : 0;
    return watch.streamed(now, capture, mainRead32);
}

} // namespace

extern "C" {

void pk_ndsd_set_language(int language) { firmwareLanguage.store(language); }

bool pk_ndsd_init(const char* romPath, const char* savePath, int sampleRate)
{
    pk_ndsd_deinit();
    // Fast memory maps the guest in 4 KB views; a 16 KB-page kernel can't: the recompiler goes through the page table.
    // Nor under an ABI translator, which never sees the patched access sites (pk_nds_abi_translated).
    if (sysconf(_SC_PAGESIZE) != 4096 || pk_nds_abi_translated()) setenv("DS_FASTMEM", "0", 0);
    d = new Ds();
    d->romPath = romPath;
    d->rate = sampleRate > 0 ? sampleRate : 48000;
    d->nds = boot(d->romPath);
    if (!d->nds) {
        pk_ndsd_deinit();
        return false;
    }
    if (savePath) {
        d->savePath = savePath;
        std::vector<u8> save;
        readFile(savePath, save);
        FILE* probe = fopen(savePath, save.empty() ? "ab" : "r+b");
        d->saveReadOnly = probe == nullptr;
        if (probe) fclose(probe);
        if (d->saveReadOnly) LOGI("save opened read-only (new saves won't persist): %s", savePath);
        // Boundless Black 2 (IMWE) needs a 1 MB save, and its code is in no save list: DSperate named a 512 KB chip from
        // its first access and every save failed (Discord, 1.7.0: "save error" on the first save). A blank or a 512 KB
        // file (one of those failed saves) is the 1 MB chip, its rest erased; melonDS picks 1 MB by itself.
        if (std::memcmp(d->nds->cart->header().game_code, "IMWE", 4) == 0 && save.size() < BOUNDLESS_SAVE)
            save.resize(BOUNDLESS_SAVE, 0xFF);
        if (!save.empty() && !d->nds->cart->load_save(save.data(), save.size()).fitted) {
            // Not the size of this game's save chip: the file is left alone (a write would cut it to the chip's size).
            LOGE("DSperate: the save isn't this game's save size (%zu bytes); not starting, so it isn't overwritten",
                save.size());
            pk_ndsd_deinit();
            return false;
        }
        d->nds->cart->clear_sram_dirty();
    }
    d->saveWrites = d->nds->cart->sram_writes();
    d->jit = attachJit(*d->nds);
    d->audio.resize(8192 * 2);
    {
        // The field read's table (pk_nds_field.cpp), as on melonDS: by the header, and a hack by a word of its code
        // (Origin HeartGold's, 0x2B73C in) - the cart's first 256 KB is all it reads.
        const u32 len = std::min<u32>(d->nds->cart->rom_size(), 0x40000);
        std::vector<u8> head(len);
        d->nds->cart->rom_read(0, head.data(), len);
        d->field = pk_nds_field_game_rom(head.data(), len);
    }
    LOGI("DSperate up: save %zu bytes, %d Hz, JIT %s", d->nds->cart->sram().size(), sampleRate, d->jit ? "on" : "off");
    return true;
}

void pk_ndsd_deinit(void)
{
    // The music copy belongs to the game: another game (or this one again) boots its own.
    music.playing = false;
    music.nds.reset();
    music.in.clear();
    music.inHead = 0;
    if (!d) return;
    if (d->nds) {
        pk_ndsd_flush_save();
        detachJit();
        d->nds.reset();
    }
    delete d;
    d = nullptr;
    touch.store(0);
}

bool pk_ndsd_active(void) { return d != nullptr; }

void pk_ndsd_set_keys(uint32_t keys)
{
    if (d) d->keys = keys & 0xFFF;
}

void pk_ndsd_touch(bool down, int x, int y)
{
    u32 cx = x < 0 ? 0 : x > PK_NDS_W - 1 ? PK_NDS_W - 1 : x;
    u32 cy = y < 0 ? 0 : y > PK_NDS_H - 1 ? PK_NDS_H - 1 : y;
    touch.store((down ? 0x80000000u : 0u) | (cx << 8) | cy);
}

void pk_ndsd_run_frame(void)
{
    if (!d) return;
    ds::NDS& n = *d->nds;
    // DSperate's frameskip is decided a frame ahead (at line 215) as drawNext is; the frame now starting was decided
    // by the last one. A frame it skips can't be shown, so the next one is drawn in its place (as pk_nds.cpp does).
    const bool skipped = n.gpu.frame_begun() && n.gpu.will_skip_frame();
    const bool draw = d->draw && !skipped;
    const bool drawNext = d->drawNext || (d->draw && !draw);
    n.gpu.set_frame_skip(!drawNext);
    n.io.set_buttons(d->keys);
    const u32 t = touch.load();
    n.io.set_touch((int) ((t >> 8) & 0xFF), (int) (t & 0xFF), (t & 0x80000000u) != 0);
    n.run_frame();
    d->drawn = draw;
    if (draw) {
        convert(n.gpu.framebuffer(0), d->top);
        convert(n.gpu.framebuffer(1), d->bottom);
    }
    takeAudio();
    d->fieldBits = pk_ndsd_field_bits();
    // The code-patch helpers after every frame, as melonDS's runFrame (pk_nds_helpers_tick), then NO HMS NEEDED's hooks.
    if (d->field) {
        pk_nds_helpers_tick(d->field, &d->helpers, mainRead32, mainWrite32, codeWrite16);
        uint32_t changed[8];
        pk_nds_call_hm_free(callMemory(), d->field, d->hmFree, pk_nds_hm_owned(), changed);
    }
    const u32 writes = n.cart->sram_writes();
    if (writes != d->saveWrites) {
        d->saveWrites = writes;
        d->saveQuiet = 0;
    } else if (n.cart->sram_dirty() && ++d->saveQuiet >= SAVE_QUIET_FRAMES) {
        pk_ndsd_flush_save();
    }
}

uint32_t* pk_ndsd_top(void) { return d ? d->top : nullptr; }
uint32_t* pk_ndsd_bottom(void) { return d ? d->bottom : nullptr; }

int pk_ndsd_read_audio(int16_t* out, int maxFrames)
{
    if (!d) return 0;
    int n = std::min(d->audioFrames, maxFrames);
    memcpy(out, d->audio.data(), (size_t) n * 2 * sizeof(s16));
    d->audioFrames = 0;
    return n;
}

void pk_ndsd_set_audio_rate(double rate)
{
    if (d && rate > 0) d->rate = rate;
}

bool pk_ndsd_save_read_only(void) { return d && d->saveReadOnly; }

bool pk_ndsd_flush_save(void)
{
    if (!d || !d->nds->cart->sram_dirty()) return false;
    d->nds->cart->clear_sram_dirty();
    writeSaveFile();
    return true;
}

int pk_ndsd_finish_save(int maxFrames)
{
    if (!d) return 0;
    int n = 0;
    u32 keys = d->keys;
    u32 t = touch.exchange(0);
    d->keys = 0;
    const auto start = std::chrono::steady_clock::now();
    while (d->nds->cart->sram_dirty() && n < maxFrames && pk_nds_finish_save_in_time(start)) {
        pk_ndsd_run_frame();
        n++;
    }
    pk_ndsd_flush_save();
    d->keys = keys;
    touch.store(t);
    return n;
}

bool pk_ndsd_save_state(const char* path)
{
    if (!d) return false;
    ds::state::Writer w;
    std::string err;
    if (!d->nds->save_state(w, err)) {
        LOGE("DSperate: savestate failed: %s", err.c_str());
        return false;
    }
    const auto& save = d->nds->cart->sram();
    u32 header[4] = {STATE_MAGIC, STATE_VERSION, save.empty() ? 0 : crcOf(save.data(), save.size()), (u32) save.size()};
    FILE* f = fopen(path, "wb");
    if (!f) return false;
    const auto& data = w.data();
    bool ok = fwrite(header, sizeof(header), 1, f) == 1 && fwrite(data.data(), 1, data.size(), f) == data.size();
    ok = fclose(f) == 0 && ok;
    return ok;
}

// A console booted with the cart and then given a state (our header already off it), or null with why in [err];
// [noMemory]: for want of memory, not for the state.
static std::unique_ptr<ds::NDS> consoleWithState(const u8* state, size_t len, std::string& err, bool& noMemory)
{
    noMemory = false;
    try {
        auto n = boot(d->romPath, &noMemory);
        if (!n) {
            err = noMemory ? "no memory for another copy of the ROM" : "the ROM didn't load";
            return nullptr;
        }
        ds::state::Reader r(state, len);
        if (!n->load_state(r, err)) return nullptr;
        n->io.start_rtc_clock();   // the device's time again, not the state's
        setCheats(*n);
        return n;
    } catch (const std::bad_alloc&) {
        err = "no memory for the state";
        noMemory = true;
        return nullptr;
    }
}

bool pk_ndsd_load_state(const char* path)
{
    if (!d) return false;
    std::vector<u8> data;
    if (!readFile(path, data) || data.size() < 16) return false;
    u32 header[4];
    memcpy(header, data.data(), sizeof(header));
    if (header[0] != STATE_MAGIC) {
        LOGE("loadstate: not a DSperate state (%08x): %s", header[0], path);
        return false;
    }
    // Into a second console: a failed load leaves its machine unusable, and the running game stays as it was.
    std::string err;
    const u8* state = data.data() + 16;
    const size_t stateLen = data.size() - 16;
    bool noMemory = false;
    auto next = consoleWithState(state, stateLen, err, noMemory);
    if (!next && noMemory && music.nds) {
        // The cart doesn't fit in memory again (a 32-bit process and a 512 MB one): the music's copy goes first...
        music.playing = false;
        music.nds.reset();
        next = consoleWithState(state, stateLen, err, noMemory);
    }
    if (!next && noMemory) {
        // ...then the game's own console, kept as a state to put back if the new one doesn't load.
        ds::state::Writer was;
        if (!d->nds->save_state(was, err)) {
            LOGE("loadstate: no memory for a second console, and the game's own state failed: %s", err.c_str());
            return false;
        }
        const bool wasDirty = d->nds->cart->sram_dirty();
        detachJit();
        d->nds.reset();
        next = consoleWithState(state, stateLen, err, noMemory);
        if (!next) {
            LOGE("loadstate failed: %s (%s)", path, err.c_str());
            d->nds = consoleWithState(was.data().data(), was.data().size(), err, noMemory);
            if (!d->nds) {
                LOGE("loadstate: the game didn't come back: %s", err.c_str());
                pk_ndsd_deinit();
                return false;
            }
            d->jit = attachJit(*d->nds);
            // Its save memory is the one it had: a save still being written goes on and reaches the file as usual.
            d->saveWrites = d->nds->cart->sram_writes();
            if (!wasDirty) d->nds->cart->clear_sram_dirty();
            d->saveQuiet = 0;
            return false;
        }
    }
    if (!next) {
        LOGE("loadstate failed: %s (%s)", path, err.c_str());
        return false;
    }
    detachJit();
    d->nds = std::move(next);
    d->jit = attachJit(*d->nds);
    d->in.clear();
    d->inHead = 0;
    d->pos = 0;
    // The state put its save memory back: the file follows, as on melonDS and the GBA (the resume only loads one
    // whose save matches the file: pk_nds_state_matches_save).
    d->saveWrites = d->nds->cart->sram_writes();
    if (!d->nds->cart->sram().empty()) writeSaveFile();
    d->nds->cart->clear_sram_dirty();
    d->saveQuiet = 0;
    pk_nds_field_reset_wild();   // a new RAM image (WILD ENCOUNTERS, WILD PIN), as melonDS's load
    return true;
}

int pk_ndsd_state_matches_save(const char* path)
{
    if (!d) return -1;
    FILE* f = fopen(path, "rb");
    if (!f) return -1;
    u32 header[4];
    bool ok = fread(header, sizeof(header), 1, f) == 1;
    fclose(f);
    if (ok && (header[0] == PK_NDS_STATE_MAGIC_MELONDS || header[0] == PK_NDS_STATE_MAGIC_BANANADS)) return 2;   // another core's: never loaded here
    if (!ok || header[0] != STATE_MAGIC || header[3] == 0) return -1;
    if (d->savePath.empty() || d->saveReadOnly) return 1;
    std::vector<u8> file;
    readFile(d->savePath.c_str(), file);
    file.resize(header[3], 0xFF);   // flash the file hasn't got yet reads erased
    return crcOf(file.data(), file.size()) == header[2] ? 1 : 0;
}

void pk_ndsd_read(uint32_t addr, uint8_t* dst, int len)
{
    if (!d) {
        memset(dst, 0, (size_t) len);
        return;
    }
    ds::NDS& n = *d->nds;
    if (addr >= ROM_WINDOW) {
        const u32 off = addr - ROM_WINDOW;
        n.cart->rom_read(off, dst, (u32) len);   // 0xFF past the end, as melonDS's read gives
        return;
    }
    if ((addr & 0xFF000000u) == MAIN_RAM) {
        const u8* m = n.bus.main_ram.get();
        const u32 mask = n.bus.main_ram_size() - 1;
        int done = 0;
        while (done < len) {
            u32 off = (addr + (u32) done) & mask;
            int k = (int) std::min<u32>(mask + 1 - off, (u32) (len - done));
            memcpy(dst + done, m + off, (size_t) k);
            done += k;
        }
        return;
    }
    // Our part of the ITCM (the hooks' code), as melonDS's pk_ndsm_read gives it: the bus can't see the TCM.
    if (addr >= PK_NDS_HOOK_ADDR && (uint64_t) addr + (uint64_t) len <= MAIN_RAM) {
        for (int i = 0; i < len; i++) dst[i] = *hostOf(addr + (u32) i);
        return;
    }
    for (int i = 0; i < len; i++) dst[i] = n.bus.dma_read8(ds::Cpu::ARM9, addr + (u32) i);
}

bool pk_ndsd_write(uint32_t addr, const uint8_t* src, int len)
{
    if (!d || (addr & 0xFF000000u) != MAIN_RAM || len <= 0) return false;
    u8* m = d->nds->bus.main_ram.get();
    const u32 mask = d->nds->bus.main_ram_size() - 1;
    for (int i = 0; i < len; i++) m[(addr + (u32) i) & mask] = src[i];
    return true;
}

int pk_ndsd_field_bits(void)
{
    if (!d || !d->field) return 0;
    ds::NDS& n = *d->nds;
    int bits = pk_nds_field_state(d->field, mainRead32, mainWrite32, d->wildOff);
    bits |= pk_nds_field_screen_touch(d->field, bits, n.gpu.engine[0].dispcnt());
    const bool darkTop = oneColour(d->top), darkBottom = oneColour(d->bottom);
    bits = pk_nds_field_screen_bits(bits, darkTop, darkBottom);
    if (!(bits & PK_NDS_FIELD_MENU)) d->menuLitFrames = 0;
    else if (!darkTop || !darkBottom) d->menuLitFrames++;
    else if (d->keepStartMenu && d->menuLitFrames > 0) pk_nds_field_keep_start_menu(d->field, mainRead32, mainWrite32);
    if ((bits & PK_NDS_FIELD_TEXT) && !bgTiles(d->field->textBg ? d->field->textBg : 3)) bits &= ~PK_NDS_FIELD_TEXT;
    if ((bits & PK_NDS_FIELD_BATTLE) && pk_nds_battle_command(d->field, mainRead32) == pk_nds_battle_selecting(d->field))
        bits |= PK_NDS_FIELD_BATTLE_INPUT;
    return bits;
}

// The game's own functions (pk_nds_call: PC / FLY) run inside melonDS: none here (0 = the field isn't free).
int pk_ndsd_action(int, const uint32_t[4]) { return 0; }
int pk_ndsd_action_status(int) { return -1; }
bool pk_ndsd_action_results(int, uint32_t*) { return false; }
void pk_ndsd_item5_effect(const uint32_t[6]) {}
void pk_ndsd_action_cancel(void) {}

void pk_ndsd_set_wild_off(bool off)
{
    if (d) d->wildOff = off;
}

// INSTANT TEXT / REUSABLE TMS's code (pk_ndsm_code_write's rules): main RAM, or our part of the ITCM.
bool pk_ndsd_code_write(uint32_t addr, const uint8_t* src, int len)
{
    if (!d || !src || len <= 0) return false;
    if ((addr & 0xFF000000u) == MAIN_RAM) {
        codeWrite(addr, src, (u32) len);
        return true;
    }
    if (addr >= PK_NDS_HOOK_ADDR && addr + (u32) len <= MAIN_RAM) {
        pk_nds_call_itcm_write(callMemory(), addr, src, (u32) len);
        return true;
    }
    return false;
}
// native-capture/dsp_dump's scriptgo: any of our ITCM (the job hook's code too), written as code. Nothing in the app calls it.
void pk_ndsd_tool_itcm_write(uint32_t addr, const uint8_t* src, uint32_t len)
{
    if (d && src && addr >= PK_NDS_HOOK_ADDR && addr + len <= MAIN_RAM) codeWrite(addr, src, len);
}

// WILD PIN: the shared field read holds it (pk_nds_field_set_wild_pin*), as on melonDS.
void pk_ndsd_set_wild_pin(int zone, int first, int count, const uint32_t* orig, int species, int min, int max)
{
    pk_nds_field_set_wild_pin(zone, first, count, orig, species, min, max);
}
void pk_ndsd_set_wild_pin_writes(int map, const uint32_t* triples, int n) { pk_nds_field_set_wild_pin_writes(map, triples, n); }
int pk_ndsd_wild_pin_state(void) { return pk_nds_field_wild_pin_state(); }
void pk_ndsd_set_hm_free(bool on)
{
    if (d) d->hmFree = on;
}

void pk_ndsd_set_keep_start_menu(bool on)
{
    if (d) d->keepStartMenu = on;
}

void pk_ndsd_set_cpu_boost(bool) {}
void pk_ndsd_set_smooth(bool) {}   // DS 60 FPS: melonDS only
void pk_ndsd_set_battle_zoom(int) {}   // BATTLE ZOOM: melonDS only

// The code-patch helpers (pk_nds_helpers_tick, after every frame in pk_ndsd_run_frame): what each is set to.
void pk_ndsd_set_exp_share(int mode, uint32_t mask)
{
    if (d) { d->helpers.expShare = mode; d->helpers.expMask = mask; }
}
void pk_ndsd_set_level_cap(int level)
{
    if (d) d->helpers.levelCap = level;
}
void pk_ndsd_set_always_catch(bool on)
{
    if (d) d->helpers.alwaysCatch = on;
}
void pk_ndsd_set_low_hp_quiet(bool on)
{
    if (d) d->helpers.lowHpQuiet = on;
}
void pk_ndsd_set_easy_fishing(bool on)
{
    if (d) d->helpers.easyFishing = on;
}
void pk_ndsd_set_field_poison_quiet(bool on)
{
    if (d) d->helpers.fieldPoisonQuiet = on;
}

int pk_ndsd_set_cheats(const uint32_t* words, int nWords, const int32_t* lengths, int nCheats)
{
    if (!d) return -1;
    std::vector<ds::cheat::Code> codes;
    int at = 0;
    for (int i = 0; i < nCheats; i++) {
        int len = lengths[i];
        if (len <= 0 || (len & 1) || at + len > nWords) break;   // whole lines only (Cheats.kt never sends less)
        ds::cheat::Code c;
        c.name = std::to_string(i);
        c.enabled = true;
        c.words.assign(words + at, words + at + len);
        at += len;
        codes.push_back(std::move(c));
    }
    d->cheats = std::move(codes);
    setCheats(*d->nds);
    return (int) d->cheats.size();
}

// STEADY music (see Music above). The song and its player's state are the field read's, as on melonDS (pk_nds.cpp's
// pk_ndsm_bgm / pk_ndsm_bgm_state): -1 for a cart whose sound system isn't mapped, so FF plays SPED-UP there.
int pk_ndsd_bgm(void)
{
    if (!d || !d->field || !d->field->currentBgm) return -1;
    // Gen 5: a stack of songs (a battle's over the field's), the playing one at its depth.
    u32 depth = d->field->bgmDepth ? mainRead32(d->field->bgmDepth) : 0;
    if (depth > 7) return -1;
    if (songStreamed(*d->nds)) return -1;   // the copy can't play it: SPED-UP, as a cart with no song mapped
    return (int) (mainRead32(d->field->currentBgm + 0x1C * depth) & 0xFFFF);
}

int pk_ndsd_bgm_state(void) { return d && d->field ? pk_nds_bgm_settle(d->field, mainRead32) : 0x7F00; }

bool pk_ndsd_music_start(void)
{
    music.playing = false;
    if (!d) return false;
    ds::state::Writer w;
    std::string err;
    if (!d->nds->save_state(w, err)) {
        LOGE("DSperate music: the game's state failed: %s", err.c_str());
        return false;
    }
    if (!music.nds && !(music.nds = boot(d->romPath))) return false;   // no memory for it: the caller plays it SPED-UP
    ds::NDS& n = *music.nds;
    ds::state::Reader r(w.data().data(), w.data().size());
    if (!n.load_state(r, err)) {
        // A failed load leaves the console unusable: the next start boots another.
        LOGE("DSperate music: the copy didn't load: %s", err.c_str());
        music.nds.reset();
        return false;
    }
    // The ARM9 stopped for good: halted with no interrupt that could wake it (Io::update_irq wakes an ARM9 only on
    // IME and IE & IF). The game's logic, screens and commands to the sound driver stop with it; the ARM7 plays on.
    n.io.cpu_io[0].ime = 0;
    n.io.cpu_io[0].ie = 0;
    n.arm9->halted = true;
    n.io.update_irq(ds::Cpu::ARM9);
    // Nobody sees its screens: no 2D lines, no 3D raster, not even on a frame that captures the display.
    n.gpu.set_frameskip_capture(true);
    n.gpu.set_frame_skip(true);
    n.gpu.set_screen_visible(1, false);
    // Whatever its SPU had mixed but not handed out yet is the game's own stream's.
    s16 drop[2048];
    while (n.spu.take(drop, 1024) > 0) {}
    music.in.clear();
    music.inHead = 0;
    music.pos = 0;
    music.gain = 1.f;
    music.gainStep = 0.f;
    music.playing = true;
    return true;
}

int pk_ndsd_music_read(int16_t* out, int maxFrames)
{
    if (!d || !music.playing || maxFrames <= 0) return 0;
    ds::NDS& n = *music.nds;
    // What the ARM7 sends the ARM9 (the sound driver's replies) taken off its FIFO, as the stopped ARM9 would have: a
    // full FIFO leaves the driver waiting for room with interrupts off, and the channels loop what they hold (a buzz).
    for (int i = 0; i < 16 && !(n.bus.read16(ds::Cpu::ARM9, 0x04000184) & 0x100); i++) n.bus.read32(ds::Cpu::ARM9, 0x04100000);
    // The shared work area's flag the ARM7's sound side waits on and the ARM9 clears each frame (pk_nds_music.cpp's
    // releaseArm7Flag: the same byte in Platinum, HeartGold and Gen 5): cleared as the ARM9 would, or it spins for good.
    u8* ram = n.bus.main_ram.get();
    ram[0x027FFF96 & (n.bus.main_ram_size() - 1)] &= ~1;
    n.run_frame();
    int got = resample(n.spu, music.in, music.inHead, music.pos, d->rate, out, maxFrames);
    if (music.gainStep > 0.f || music.gain < 1.f) {
        // Ramped across the frame, so the fade has no steps.
        float from = music.gain, to = std::max(0.f, music.gain - music.gainStep);
        for (int i = 0; i < got; i++) {
            float g = from + (to - from) * i / std::max(1, got);
            out[i * 2] = (int16_t) (out[i * 2] * g);
            out[i * 2 + 1] = (int16_t) (out[i * 2 + 1] * g);
        }
        music.gain = to;
    }
    return got;
}

void pk_ndsd_music_fade_out(int frames)
{
    if (music.gainStep == 0.f && music.gain > 0.f) music.gainStep = music.gain / std::max(1, frames);
}

void pk_ndsd_music_stop(void) { music.playing = false; }

// EXPAND draws melonDS's polygons past the screen: none here.
void pk_ndsd_wide_enable(bool) {}
bool pk_ndsd_wide_draw(uint32_t*, int, int, int, int) { return false; }
void pk_ndsd_wide_window(int, int, int, int) {}

void pk_ndsd_set_draw(bool draw, bool drawNext)
{
    if (!d) return;
    d->draw = draw;
    d->drawNext = drawNext;
}

bool pk_ndsd_frame_drawn(void) { return d && d->drawn; }

int pk_ndsd_wide_scene(void)
{
    // As pk_nds.cpp's (WideCamera.SCENE_*): the HUD and the hold read it with EXPAND off too.
    int b = d ? d->fieldBits : 0;
    if (b & PK_NDS_FIELD_BATTLE) return 4;
    u16 mb = d ? d->nds->gpu.engine[0].master_bright() : 0;
    if (((mb >> 14) == 1 || (mb >> 14) == 2) && (mb & 0x1F) >= 16) return 5;
    if (b & PK_NDS_FIELD_MENU) return 6;
    if (!(b & PK_NDS_FIELD_SCREEN)) return 4;
    return (b & PK_NDS_FIELD_TEXT) ? 1 : 0;
}

int pk_ndsd_fade(void)
{
    if (!d) return 0;
    return fadeFactor(d->nds->gpu.engine[0].master_bright()) | (fadeFactor(d->nds->gpu.engine[1].master_bright()) << 8);
}

// DS RESOLUTION is melonDS's OpenGL renderer: always the DS's own here.
void pk_ndsd_set_scale(int) {}
int pk_ndsd_scale(void) { return 1; }
bool pk_ndsd_presented(void) { return false; }
bool pk_ndsd_gpu_frame_info(int64_t, int32_t[6]) { return false; }

bool pk_ndsd_rom_code(char out[5])
{
    if (!d) return false;
    memcpy(out, d->nds->cart->header().game_code, 4);
    out[4] = 0;
    return true;
}

int pk_ndsd_rom_revision(void) { return d ? d->nds->cart->header().rom_version : -1; }

uint32_t pk_ndsd_rom_size(void) { return d ? d->nds->cart->rom_size() : 0; }

const uint8_t* pk_ndsd_dtcm(void) { return d ? d->nds->bus.dtcm.get() : nullptr; }

} // extern "C"
