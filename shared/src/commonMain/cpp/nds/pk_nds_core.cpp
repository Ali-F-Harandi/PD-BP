// pk_nds.h's calls, handed to the DS core that's up: melonDS (pk_nds.cpp), DSperate (pk_nds_dsp.cpp) or BananaDS
// (libpkbananads.so, bananads/pk_nds_bnd.cpp). See
// pk_nds_cores.h. With no DS up every call goes to melonDS's, which does nothing then (as it always did).

#include "pk_nds_cores.h"
#include "pk_nds_music_watch.h"

#include <atomic>
#include <cstdio>
#include <vector>
#ifdef __ANDROID__
#include <android/log.h>
#endif

namespace {

std::atomic<int> language {-1};   // pk_nds_set_language

// Every core's direct boot copies the firmware's user settings to 0x027FFC80 (melonDS's FirmwareMem::SetupDirectBoot,
// DSperate's setup_direct_boot), where the games' SDK reads the language (+0x64, bits 0-2). Written there before the
// first frame, so the three cores need no firmware of their own.
void applyLanguage()
{
    const int lang = language.load();
    if (lang < 0 || lang > 5 || !pk_nds_active()) return;
    uint8_t v[2];
    pk_nds_read(0x027FFCE4u, v, 2);
    const uint16_t settings = (uint16_t) ((v[0] | (v[1] << 8)) & ~7u) | (uint16_t) lang;
    v[0] = (uint8_t) settings;
    v[1] = (uint8_t) (settings >> 8);
    pk_nds_write(0x027FFCE4u, v, 2);
}

} // namespace

extern "C" void pk_nds_set_language(int lang)
{
    language.store(lang);
    pk_ndsm_set_language(lang);   // and in each core's firmware, which some games read instead
#ifdef PK_NDS_MULTI_CORE
    pk_ndsd_set_language(lang);
    pk_ndsb_set_language(lang);
#endif
}

extern "C" bool pk_nds_slot2_put(const uint8_t* rom, size_t romLen, const uint8_t* save, size_t saveLen);

namespace {

std::vector<uint8_t> slot2Rom, slot2Save;   // pk_nds_set_slot2, until the next init puts it in

// Before the first frame: the games look at the slot as they start. The core has its own copy then.
void putSlot2()
{
    std::vector<uint8_t> rom, save;
    rom.swap(slot2Rom);
    save.swap(slot2Save);
    if (!rom.empty()) pk_nds_slot2_put(rom.data(), rom.size(), save.data(), save.size());
}

} // namespace

extern "C" void pk_nds_set_slot2(const uint8_t* rom, size_t romLen, const uint8_t* save, size_t saveLen)
{
    slot2Rom.assign(rom, rom + (rom ? romLen : 0));
    slot2Save.assign(save, save + (save ? saveLen : 0));
}

namespace {

PkNdsMusicWatch musicWatch;   // emu thread

} // namespace

extern "C" int pk_nds_music_play(int16_t* out, int maxFrames)
{
    const int got = pk_nds_music_read(out, maxFrames);
    if (!musicWatch.dead(out, got, pk_nds_bgm(), pk_nds_bgm_state())) return got;
    const bool ok = pk_nds_music_start();
#ifdef __ANDROID__
    __android_log_print(ANDROID_LOG_INFO, "pokedaisy/nds", "the music copy of song %d played nothing: copied again%s", pk_nds_bgm(), ok ? "" : ", FAILED");
#else
    fprintf(stderr, "pokedaisy/nds: the music copy of song %d played nothing: copied again%s\n", pk_nds_bgm(), ok ? "" : ", FAILED");
#endif
    return got;
}

#ifdef PK_NDS_MULTI_CORE

namespace {

std::atomic<int> wanted {PK_NDS_CORE_MELONDS};   // the next init's (pk_nds_set_core)
std::atomic<int> up {PK_NDS_CORE_MELONDS};       // the one up (melonDS's calls with none: they do nothing then)

} // namespace

extern "C" {

void pk_nds_set_core(int core)
{
    wanted.store(core == PK_NDS_CORE_DSPERATE || core == PK_NDS_CORE_BANANADS ? core : PK_NDS_CORE_MELONDS);
}

int pk_nds_core(void)
{
    if (pk_ndsd_active()) return PK_NDS_CORE_DSPERATE;
    if (pk_ndsb_active()) return PK_NDS_CORE_BANANADS;
    return pk_ndsm_active() ? PK_NDS_CORE_MELONDS : -1;
}

bool pk_nds_init(const char* romPath, const char* savePath, int sampleRate)
{
    pk_nds_deinit();
    const int core = wanted.load();
    bool ok = core == PK_NDS_CORE_DSPERATE ? pk_ndsd_init(romPath, savePath, sampleRate)
        : core == PK_NDS_CORE_BANANADS ? pk_ndsb_init(romPath, savePath, sampleRate)
        : pk_ndsm_init(romPath, savePath, sampleRate);
    up.store(ok ? core : PK_NDS_CORE_MELONDS);
    if (ok) {
        applyLanguage();
        putSlot2();
    }
    return ok;
}

void pk_nds_deinit(void)
{
    pk_ndsd_deinit();
    pk_ndsb_deinit();
    pk_ndsm_deinit();
    up.store(PK_NDS_CORE_MELONDS);
}

bool pk_nds_active(void) { return pk_ndsd_active() || pk_ndsb_active() || pk_ndsm_active(); }

// Both keep it for their next start: only the core that's up sets a clock now.
void pk_nds_set_clock_offset(int64_t seconds)
{
    pk_ndsm_set_clock_offset(seconds);
    pk_ndsd_set_clock_offset(seconds);
}

int pk_nds_game_crashed(void) { return pk_ndsd_active() ? pk_ndsd_game_crashed() : pk_ndsm_game_crashed(); }

#define PK_NDS_DISPATCH(ret, name, params, args) \
    ret pk_nds_##name params \
    { \
        switch (up.load(std::memory_order_relaxed)) { \
        case PK_NDS_CORE_DSPERATE: return pk_ndsd_##name args; \
        case PK_NDS_CORE_BANANADS: return pk_ndsb_##name args; \
        default: return pk_ndsm_##name args; \
        } \
    }
PK_NDS_CORE_CALLS(PK_NDS_DISPATCH)
#undef PK_NDS_DISPATCH

} // extern "C"

#else

extern "C" {

void pk_nds_set_core(int core) { (void) core; }

int pk_nds_core(void) { return pk_ndsm_active() ? PK_NDS_CORE_MELONDS : -1; }

bool pk_nds_init(const char* romPath, const char* savePath, int sampleRate)
{
    pk_nds_deinit();
    const bool ok = pk_ndsm_init(romPath, savePath, sampleRate);
    if (ok) {
        applyLanguage();
        putSlot2();
    }
    return ok;
}

void pk_nds_deinit(void) { pk_ndsm_deinit(); }

bool pk_nds_active(void) { return pk_ndsm_active(); }

void pk_nds_set_clock_offset(int64_t seconds) { pk_ndsm_set_clock_offset(seconds); }

int pk_nds_game_crashed(void) { return pk_ndsm_game_crashed(); }

#define PK_NDS_DISPATCH(ret, name, params, args) \
    ret pk_nds_##name params \
    { \
        return pk_ndsm_##name args; \
    }
PK_NDS_CORE_CALLS(PK_NDS_DISPATCH)
#undef PK_NDS_DISPATCH

} // extern "C"

#endif

#include <cstring>

namespace {
uint32_t bottomSeen[PK_NDS_W * PK_NDS_H];   // the bottom screen as pk_nds_bottom_changes last saw it
uint32_t bottomChanges = 0;
}

extern "C" uint32_t pk_nds_bottom_changes(void)
{
    const uint32_t* now = pk_nds_active() ? pk_nds_bottom() : nullptr;
    if (now && std::memcmp(now, bottomSeen, sizeof bottomSeen) != 0) {
        std::memcpy(bottomSeen, now, sizeof bottomSeen);
        bottomChanges++;
    }
    return bottomChanges;
}
