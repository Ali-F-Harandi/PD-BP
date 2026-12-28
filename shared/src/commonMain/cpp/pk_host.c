// Around a core's save and clock, for every host: pk_host.h. GPL-3.0 (see NOTICE).
#include "pk_host.h"
#include "pk_rom_touch.h"

#include <stdbool.h>
#include <stdio.h>
#include <string.h>
#include <time.h>

#include <mgba/core/core.h>
#include <mgba/internal/gba/gba.h>
#include <mgba/internal/gba/overrides.h>
#ifdef M_CORE_GB
#include <mgba/internal/gb/gb.h>
#endif

#ifdef __ANDROID__
#include <android/log.h>
#define PK_LOG(...) __android_log_print(ANDROID_LOG_INFO, "pokedaisy/jni", __VA_ARGS__)
#else
#define PK_LOG(...)
#endif

int pk_save_dirty(struct mCore* core) {
    if (core->platform(core) == mPLATFORM_GBA) return ((struct GBA*) core->board)->memory.savedata.dirty != 0;
#ifdef M_CORE_GB
    if (core->platform(core) == mPLATFORM_GB) return ((struct GB*) core->board)->sramDirty != 0;
#endif
    return 0;
}

int pk_finish_save(struct mCore* core, int maxFrames, void (*afterFrame)(void)) {
    int n = 0;
    if (pk_save_dirty(core)) core->setKeys(core, 0);
    while (n < maxFrames && pk_save_dirty(core)) {
        core->runFrame(core);
        if (afterFrame) afterFrame();
        n++;
    }
    return n;
}

// A FireRed / LeafGreen / Emerald hack whose Game Freak title (0x108) was renamed: mGBA gives an unknown Pokemon ROM its
// clock (and FLASH1M) only while that title still reads "pokemon red version" / "pokemon emerald version", so these got
// none - Oops All Eevees! ("pokemon oops all eevees") then said "The correct system time could not be read." after its
// title screen (Discord, 1.6.2-beta.1; headless the same). Quetzal 0.8.4's and Emerald Rogue's titles are renamed too.
// The retail carts keep their own titles, and a ROM with no such title (Dreamstone) isn't touched.
static bool renamedPokemonHack(const struct GBA* gba) {
    const char* rom = (const char*) gba->memory.rom;
    if (!rom || gba->memory.romSize < 0x120) return false;
    pk_rom_touch(rom, 0x120);
    const char* code = rom + 0xAC;
    if (strncmp(code, "BPR", 3) && strncmp(code, "BPG", 3) && strncmp(code, "BPE", 3)) return false;
    const char* title = rom + 0x108;
    if (strncmp(title, "pokemon ", 8)) return false;
    static const char* const retail[] = { "pokemon red version", "pokemon green version", "pokemon emerald version" };
    for (size_t i = 0; i < sizeof retail / sizeof *retail; i++)
        if (!strncmp(title, retail[i], strlen(retail[i]) + 1)) return false;
    return true;
}

int64_t pk_clock_offset_seconds = 0;

#define PK_DAY 86400
#define PK_GEN2_DAYS 140   // Gold / Silver / Crystal keep the clock's days modulo this (FixDays): twenty whole weeks

#ifdef M_CORE_GB
static struct GB* clockCart(struct mCore* core) {
    if (!core || core->platform(core) != mPLATFORM_GB) return NULL;
    struct GB* gb = (struct GB*) core->board;
    return gb && gb->memory.mbcType == GB_MBC3_RTC ? gb : NULL;
}

static int64_t clockNow(struct GB* gb) {
    struct mRTCSource* rtc = gb->memory.rtc;
    if (!rtc) return time(NULL);
    if (rtc->sample) rtc->sample(rtc);
    return rtc->unixTime(rtc);
}

static int64_t clockRegs(const struct GB* gb) {
    const uint8_t* r = gb->memory.rtcRegs;
    return r[0] + 60 * (int64_t) r[1] + 3600 * (int64_t) r[2] + PK_DAY * (int64_t) (r[3] | (r[4] & 1) << 8);
}

// The carry (0x80) and halt (0x40) bits are left to the caller.
static void clockSetRegs(struct GB* gb, int64_t seconds, int64_t now) {
    uint8_t* r = gb->memory.rtcRegs;
    int64_t days = seconds / PK_DAY;
    r[0] = seconds % 60;
    r[1] = seconds / 60 % 60;
    r[2] = seconds / 3600 % 24;
    r[3] = days & 0xFF;
    r[4] = (r[4] & 0xFE) | (days >> 8 & 1);
    gb->memory.rtcLastLatch = now;
}
#endif

void pk_gb_clock_settle(struct mCore* core) {
#ifdef M_CORE_GB
    struct GB* gb = clockCart(core);
    if (!gb) return;
    int64_t now = clockNow(gb), past = now - (int64_t) gb->memory.rtcLastLatch;
    if (past >= 0) return;
    int64_t clock = (clockRegs(gb) + past) % (PK_GEN2_DAYS * (int64_t) PK_DAY);
    clockSetRegs(gb, clock < 0 ? clock + PK_GEN2_DAYS * (int64_t) PK_DAY : clock, now);
#else
    (void) core;
#endif
}

int64_t pk_gb_clock_get(struct mCore* core) {
#ifdef M_CORE_GB
    struct GB* gb = clockCart(core);
    if (gb) {
        pk_gb_clock_settle(core);
        return clockRegs(gb) + clockNow(gb) - (int64_t) gb->memory.rtcLastLatch;
    }
#else
    (void) core;
#endif
    return -1;
}

bool pk_gb_clock_set(struct mCore* core, int64_t seconds) {
#ifdef M_CORE_GB
    struct GB* gb = clockCart(core);
    if (gb && seconds >= 0) {
        gb->memory.rtcRegs[4] = 0;
        clockSetRegs(gb, seconds % (PK_GEN2_DAYS * (int64_t) PK_DAY), clockNow(gb));
        return true;
    }
#else
    (void) core;
    (void) seconds;
#endif
    return false;
}

#ifdef M_CORE_GB
static uint64_t clockWord(const uint8_t* p, int bytes) {
    uint64_t v = 0;
    for (int i = bytes; i--;) v = v << 8 | p[i];
    return v;
}
#endif

bool pk_gb_clock_import(struct mCore* core, const char* savePath, int64_t saveSize) {
#ifdef M_CORE_GB
    struct GB* gb = clockCart(core);
    // A save with anything after its data has a clock of its own.
    if (!gb || !savePath || saveSize <= 0 || saveSize > (int64_t) gb->sramSize) return false;
    const char* slash = strrchr(savePath, '/');
    const char* ext = strrchr(savePath, '.');
    char path[4096];
    if (!ext || (slash && ext < slash) || (size_t) (ext - savePath) + 5 > sizeof path) return false;
    snprintf(path, sizeof path, "%.*s.rtc", (int) (ext - savePath), savePath);
    FILE* f = fopen(path, "rb");
    if (!f) return false;
    uint8_t b[49];
    size_t n = fread(b, 1, sizeof b, f);
    fclose(f);
    int64_t today = time(NULL);
    if (n == 8) {   // Gambatte's: when the clock stood at zero
        int64_t zero = (int64_t) clockWord(b, 8);
        if (zero <= 0 || zero > today) return false;
        gb->memory.rtcRegs[4] = 0;
        clockSetRegs(gb, (today - zero) % (PK_GEN2_DAYS * (int64_t) PK_DAY), today);
    } else if (n == 48) {   // mGBA's own: five clock words, the five latched ones, when they were latched
        int64_t when = (int64_t) clockWord(b + 40, 8);
        const uint64_t s = clockWord(b + 20, 4), m = clockWord(b + 24, 4), h = clockWord(b + 28, 4);
        const uint64_t low = clockWord(b + 32, 4), high = clockWord(b + 36, 4);
        if (when <= 0 || when > today || s > 59 || m > 59 || h > 23 || low > 255 || high > 255) return false;
        gb->memory.rtcRegs[4] = (uint8_t) high & 0xC0;
        clockSetRegs(gb, (int64_t) (s + 60 * m + 3600 * h + PK_DAY * (low | (high & 1) << 8)), when);
    } else return false;
    PK_LOG("the save has no clock: taken from its .rtc file (%d bytes)", (int) n);
    pk_gb_clock_settle(core);
    return true;
#else
    (void) core;
    (void) savePath;
    (void) saveSize;
    return false;
#endif
}

void pk_core_clock_offset(struct mCore* core, int64_t seconds) {
    core->rtc.override = seconds ? RTC_WALLCLOCK_OFFSET : RTC_NO_OVERRIDE;
    core->rtc.value = seconds * 1000;
    pk_gb_clock_settle(core);
}

void pk_apply_clock_offset(struct mCore* core) {
    if (core) pk_core_clock_offset(core, pk_clock_offset_seconds);
}

void pk_heal_rtc(struct mCore* core) {
    pk_apply_clock_offset(core);
    if (!core || core->platform(core) != mPLATFORM_GBA) return;
    struct GBA* gba = (struct GBA*) core->board;
    // The clock mGBA gives a hack that kept its title (GBAOverrideApplyDefaults' Pokemon rule), read from the save's
    // last 16 bytes like it; its savetype is left to the save's own detection.
    if (!(gba->memory.hw.devices & HW_RTC) && renamedPokemonHack(gba)) {
        struct GBACartridgeOverride o = { .savetype = SAVEDATA_AUTODETECT, .hardware = HW_RTC, .idleLoop = IDLE_LOOP_NONE,
                                          .vbaBugCompat = gba->vbaBugCompat };
        memcpy(o.id, (const char*) gba->memory.rom + 0xAC, sizeof o.id);
        GBAOverrideApply(gba, &o);
        PK_LOG("RTC on: a Pokemon hack with its own title (%.24s)", (const char*) gba->memory.rom + 0x108);
    }
    struct GBARTC* rtc = &gba->memory.hw.rtc;
    if (!(gba->memory.hw.devices & HW_RTC)) return;
    const char* code = gba->memory.rom && gba->memory.romSize > 0xB0 ? (const char*) gba->memory.rom + 0xAC : "";
    bool pokemon = !strncmp(code, "AXV", 3) || !strncmp(code, "AXP", 3) || !strncmp(code, "BPE", 3);
    if (!RTCControlIsPoweroff(rtc->control) && (RTCControlIsHour24(rtc->control) || !pokemon)) return;
    PK_LOG("RTC from the save: control 0x%02x (%s), reset to a running 24-hour clock", (unsigned) rtc->control,
           RTCControlIsPoweroff(rtc->control) ? "battery dead" : "12-hour");
    rtc->control = RTCControlFillHour24(0);
    rtc->offset = 0;
}
