// The note of the loaded save after a state load (core/pd_save_note.c), on chips made here: no ROM or save needed.
#include "pd_game.h"
#include "pd_save_note.h"
#include <stdio.h>
#include <string.h>

enum { SECTOR = 0x1000, CHIP = 32 * SECTOR, NEW = 0x5B0C, NOTE = 0x5AF4 };
static uint8_t was[CHIP], now[CHIP], ram[0x8000], before[0x8000];
static int failed;
#define CHECK(x) do { if (!(x)) { printf("save_note_test.c:%d: %s\n", __LINE__, #x); failed = 1; } } while (0)

static void w16(uint8_t* p, unsigned v) { p[0] = (uint8_t) v; p[1] = (uint8_t) (v >> 8); }
static void w32(uint8_t* p, uint32_t v) { w16(p, v & 0xFFFF); w16(p + 2, v >> 16); }
static uint32_t r32(const uint8_t* p) { return p[0] | p[1] << 8 | p[2] << 16 | (uint32_t) p[3] << 24; }

// [sectors] of save [count] as the game writes them: the slot by the count's parity, turned by the count.
static void save(uint8_t* chip, uint32_t count, const char* version, int sectors) {
    const int slot = count & 1;
    for (int id = 0; id < sectors; id++) {
        uint8_t* p = chip + (slot * 14 + (id + count) % 14) * SECTOR;
        memset(p, 0, SECTOR);
        uint32_t sum = 0;
        for (int o = 0; o < 0xF80; o += 4) { w32(p + o, count * 77 + (uint32_t) (id * 5 + o)); sum += r32(p + o); }
        w16(p + 0xFF4, (unsigned) id);
        w16(p + 0xFF6, ((sum >> 16) + sum) & 0xFFFF);
        w32(p + 0xFF8, 0x08012025);
        w32(p + 0xFFC, count);
    }
    uint8_t* hall = chip + (28 + slot) * SECTOR;
    memcpy(hall, version, 4);
    w32(hall + 0xFFC, count);
}
static void chip(uint8_t* c, uint32_t count) { // a chip saved to [count] times
    memset(c, 0xFF, CHIP);
    for (uint32_t n = count > 1 ? count - 1 : 1; n && n <= count; n++) save(c, n, "BX21", 14);
}
static void loaded(uint32_t counterAt, uint32_t count) {
    memset(ram, 0xEE, sizeof ram);
    w32(ram + counterAt, count);
    w16(ram + counterAt + 4, count % 14);
    memcpy(before, ram, sizeof ram);
}

int main(void) {
    struct pd_config v121 = { .saveCounter = 0x03005B0C, .loadedSave = 0x03005AF4 }, v12 = { .saveCounter = 0x03005AF4 }, other = { 0 };

    // A state of save 3, loaded over save 6.
    chip(was, 3); chip(now, 6); loaded(NEW, 3);
    CHECK(pd_save_note_refresh(&v121, ram, was, now, CHIP));
    CHECK(r32(ram + NEW) == 6 && ram[NEW + 4] == 6 && ram[NEW + 5] == 0);
    CHECK(r32(ram + NOTE) == 6 && ram[NOTE + 4] == 0 && ram[NOTE + 5] == 6 && ram[NOTE + 6] == 21);
    for (int id = 0; id < 14; id++) CHECK(ram[NOTE + 7 + id] == (id + 6) % 14);
    for (int i = 0; i < (int) sizeof ram; i++) // nothing else moved (the 3 bytes between the two aren't ours)
        if ((i < NOTE || i >= NOTE + 21) && (i < NEW || i >= NEW + 6)) CHECK(ram[i] == before[i]);

    // The older versions keep the counter alone; the slot is the odd one here.
    chip(now, 17); loaded(NOTE, 3);
    CHECK(pd_save_note_refresh(&v12, ram, was, now, CHIP));
    CHECK(r32(ram + NOTE) == 17 && ram[NOTE + 4] == 3 && ram[NOTE + 6] == 0xEE);

    // Already stuck: the state's own chip is ahead of its RAM too.
    chip(was, 5); chip(now, 6); loaded(NEW, 3);
    CHECK(pd_save_note_refresh(&v121, ram, was, now, CHIP) && r32(ram + NEW) == 6);

    chip(was, 6);
    loaded(NEW, 3);
    CHECK(pd_save_note_refresh(&v121, ram, was, now, CHIP) && r32(ram + NEW) == 6);

    // The newest save doesn't hold together: the one before it, as the game itself falls back.
    chip(was, 3); chip(now, 6); now[(6 % 14) * SECTOR + 8] ^= 1; loaded(NEW, 3);
    CHECK(pd_save_note_refresh(&v121, ram, was, now, CHIP) && r32(ram + NEW) == 5 && ram[NOTE + 4] == 1);

    // No save on the chip: as a new game, where the game keeps a note.
    memset(now, 0xFF, CHIP); loaded(NEW, 3);
    CHECK(pd_save_note_refresh(&v121, ram, was, now, CHIP) && !r32(ram + NEW) && !r32(ram + NOTE) && !ram[NOTE + 6]);
    loaded(NOTE, 3);
    CHECK(!pd_save_note_refresh(&v12, ram, was, now, CHIP) && !memcmp(ram, before, sizeof ram));

    // Left alone: the same save, a game without the addresses, a chip of something else, a slot with no version.
    chip(now, 3); loaded(NEW, 3);
    CHECK(!pd_save_note_refresh(&v121, ram, was, now, CHIP));
    memset(was, 0xFF, CHIP); memset(now, 0xFF, CHIP); loaded(NEW, 0); // a new game, never saved
    CHECK(!pd_save_note_refresh(&v121, ram, was, now, CHIP) && !memcmp(ram, before, sizeof ram));
    chip(was, 3); chip(now, 6); loaded(NEW, 3);
    CHECK(!pd_save_note_refresh(&other, ram, was, now, CHIP) && !pd_save_note_refresh(NULL, ram, was, now, CHIP));
    CHECK(!pd_save_note_refresh(&v121, ram, was, now, 0x10000));
    now[28 * SECTOR] = 0;
    CHECK(!pd_save_note_refresh(&v121, ram, was, now, CHIP));
    memset(now, 0x5A, CHIP);
    CHECK(!pd_save_note_refresh(&v121, ram, was, now, CHIP));
    CHECK(!memcmp(ram, before, sizeof ram));

    // Made in the middle of save 4: at its start, after nine sectors, and in a first ever save.
    chip(now, 6); loaded(NEW, 4);
    CHECK(!pd_save_note_refresh(&v121, ram, was, now, CHIP));
    save(was, 4, "BX21", 9);
    CHECK(!pd_save_note_refresh(&v121, ram, was, now, CHIP) && !memcmp(ram, before, sizeof ram));
    memset(was, 0xFF, CHIP); loaded(NEW, 1);
    CHECK(!pd_save_note_refresh(&v121, ram, was, now, CHIP) && !memcmp(ram, before, sizeof ram));

    printf(failed ? "save_note_test: FAILED\n" : "save_note_test: OK\n");
    return failed;
}
