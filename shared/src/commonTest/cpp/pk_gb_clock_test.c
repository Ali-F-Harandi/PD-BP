// Gold / Silver / Crystal's cartridge clock (pk_host.h): GAME CLOCK back and forth, the button's setting, a RetroArch
// .rtc file, over make_diagnostic.py's MBC3 + clock ROM. It never reads the clock (the registers only move here) and
// writes its save once as it boots: the clock reaches the file with that, some 15 frames in.
#include "pk_api.h"
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <sys/stat.h>
#include <time.h>
#include <unistd.h>

#define CHECK(c) do { if (!(c)) { fprintf(stderr, "FAIL %s:%d: %s\n", __FILE__, __LINE__, #c); return 1; } } while (0)
#define DAY 86400
#define CYCLE (140 * (int64_t) DAY)

static bool near(int64_t clock, int64_t want) {   // the device's clock runs on meanwhile
    int64_t off = ((clock - want) % CYCLE + CYCLE) % CYCLE;
    return clock >= 0 && off <= 3;
}
static void put(FILE* f, uint64_t v, int bytes) { for (int i = 0; i < bytes; i++) fputc((int) (v >> (8 * i) & 0xFF), f); }
static bool blank(const char* path) {
    FILE* f = fopen(path, "wb");
    if (!f) return false;
    for (int i = 0; i < 32768; i++) fputc(0x11, f);
    return !fclose(f);
}
static void saved(void) { for (int i = 0; i < 60; i++) pk_api_run_frame(); }
static uint32_t word(const char* path, long at) {
    FILE* f = fopen(path, "rb");
    uint32_t v = 0;
    if (!f) return ~0u;
    if (!fseek(f, at, SEEK_SET)) for (int i = 0; i < 4; i++) v |= (uint32_t) (fgetc(f) & 0xFF) << (8 * i);
    fclose(f);
    return v;
}

int main(int argc, char** argv) {
    CHECK(argc == 2);
    char rom[1024], plain[1024], save[1024], rtc[1024], state[1024];
    snprintf(rom, sizeof rom, "%s/diagnostic-clock.gb", argv[1]);
    snprintf(plain, sizeof plain, "%s/diagnostic.gb", argv[1]);
    snprintf(save, sizeof save, "%s/clock-test.sav", argv[1]);
    snprintf(rtc, sizeof rtc, "%s/clock-test.rtc", argv[1]);
    snprintf(state, sizeof state, "%s/clock-test.ss", argv[1]);
    unlink(save); unlink(rtc); unlink(state);

    CHECK(pk_api_gb_clock() == -1);
    CHECK(pk_api_init(plain, NULL));   // no clock in the cart
    CHECK(pk_api_gb_clock() == -1 && !pk_api_gb_clock_set(5));
    pk_api_deinit();

    // Back 13 hours from day 0 and from day 3, over restarts, and off again: where it was, no carry bit.
    for (int day = 0; day <= 3; day += 3) {
        const int64_t start = day * (int64_t) DAY + 3600;
        unlink(save);
        pk_api_set_clock_offset(0);
        CHECK(pk_api_init(rom, save));
        CHECK(pk_api_gb_clock_set(start) && near(pk_api_gb_clock(), start));
        CHECK(pk_api_save_state(state));
        pk_api_set_clock_offset(-13 * 3600);
        pk_api_run_frame();
        CHECK(near(pk_api_gb_clock(), start - 13 * 3600));
        saved();
        pk_api_deinit();
        CHECK(!(word(save, 32768 + 16) & 0x80) && !(word(save, 32768 + 36) & 0x80));
        CHECK(pk_api_init(rom, save));
        CHECK(near(pk_api_gb_clock(), start - 13 * 3600));
        CHECK(pk_api_load_state(state));   // made at the device's time: the pick holds
        CHECK(near(pk_api_gb_clock(), start - 13 * 3600));
        pk_api_deinit();
        pk_api_set_clock_offset(0);
        CHECK(pk_api_init(rom, save));
        CHECK(near(pk_api_gb_clock(), start));
        saved();
        pk_api_deinit();
        CHECK(!(word(save, 32768 + 16) & 0x80));
    }

    // CLOCK's pick of an hour ends GAME CLOCK's shift and sets the clock in one go, with no frame between: what's set stays.
    for (int shift = -13; shift <= 5; shift += 18) {
        const int64_t start = 3 * (int64_t) DAY + 3600, want = 4 * (int64_t) DAY + 18 * 3600;
        unlink(save);
        pk_api_set_clock_offset(0);
        CHECK(pk_api_init(rom, save));
        CHECK(pk_api_gb_clock_set(start));
        pk_api_set_clock_offset(shift * 3600);
        pk_api_run_frame();
        CHECK(near(pk_api_gb_clock(), start + shift * 3600));
        pk_api_set_clock_offset(0);
        CHECK(near(pk_api_gb_clock(), start));
        CHECK(pk_api_gb_clock_set(want) && near(pk_api_gb_clock(), want));
        pk_api_run_frame();
        CHECK(near(pk_api_gb_clock(), want));
        saved();
        pk_api_deinit();
        CHECK(pk_api_init(rom, save));
        CHECK(near(pk_api_gb_clock(), want));
        pk_api_deinit();
    }

    // A state made before the game closed still belongs to its save, whatever the clock after its data says by then.
    CHECK(pk_api_init(rom, save));
    saved();
    CHECK(pk_api_save_state(state));
    CHECK(pk_api_state_matches_save(state) == 1);
    CHECK(pk_api_gb_clock_set(9 * (int64_t) DAY));
    pk_api_deinit();
    CHECK(pk_api_init(rom, save));
    saved();
    CHECK(pk_api_state_matches_save(state) == 1);
    pk_api_deinit();

    // A RetroArch save: no clock after its data. Gambatte's file says when it was zero; it's only read, and the save's own
    // clock wins once there is one.
    const int64_t past = 5 * (int64_t) DAY + 7200;
    CHECK(blank(save));
    FILE* f = fopen(rtc, "wb"); CHECK(f); put(f, (uint64_t) (time(NULL) - past), 8); fclose(f);
    CHECK(pk_api_init(rom, save));
    CHECK(near(pk_api_gb_clock(), past));
    CHECK(pk_api_gb_clock_set(past + DAY));
    saved();
    pk_api_deinit();
    struct stat st;
    CHECK(!stat(rtc, &st) && st.st_size == 8 && !stat(save, &st) && st.st_size == 32768 + 48);
    CHECK(pk_api_init(rom, save));
    CHECK(near(pk_api_gb_clock(), past + DAY));
    pk_api_deinit();
    // A year and more on: whole 140-day rounds off, the weekday kept.
    CHECK(blank(save));
    f = fopen(rtc, "wb"); CHECK(f); put(f, (uint64_t) (time(NULL) - 417 * (int64_t) DAY), 8); fclose(f);
    CHECK(pk_api_init(rom, save));
    CHECK(near(pk_api_gb_clock(), 417 * (int64_t) DAY));
    pk_api_deinit();
    // mGBA's 48 bytes: latched 2 days 3:04:05, an hour ago.
    CHECK(blank(save));
    f = fopen(rtc, "wb"); CHECK(f);
    for (int i = 0; i < 5; i++) put(f, 0, 4);
    put(f, 5, 4); put(f, 4, 4); put(f, 3, 4); put(f, 2, 4); put(f, 0, 4); put(f, (uint64_t) (time(NULL) - 3600), 8); fclose(f);
    CHECK(pk_api_init(rom, save));
    CHECK(near(pk_api_gb_clock(), 2 * (int64_t) DAY + 4 * 3600 + 4 * 60 + 5));
    pk_api_deinit();
    // Neither's, or from the future: as with no file, from zero.
    for (int bad = 0; bad < 2; bad++) {
        CHECK(blank(save));
        f = fopen(rtc, "wb"); CHECK(f); put(f, (uint64_t) (time(NULL) + 9999), bad ? 8 : 5); fclose(f);
        CHECK(pk_api_init(rom, save));
        CHECK(near(pk_api_gb_clock(), 0));
        pk_api_deinit();
    }
    puts("pk_gb_clock: all passed");
    return 0;
}
