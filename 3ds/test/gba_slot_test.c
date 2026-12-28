// pd_gba_slot.c: which games look in the DS's second slot, and what of a DS game's writing may go into the GBA game's file. The
// app's GbaSlotTest, on made-up saves; then a real migration's, given as CODE=before=after (none are in the repo).
//
//   build/pd_gba_slot_test "BPRE=<the GBA save before>=<after the DS game took six>"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../core/pd_gba_slot.h"
#include "../core/pd_save.h"

static int failures;
#define CHECK(c, ...) do { if (!(c)) { failures++; printf("FAIL %s:%d: ", __FILE__, __LINE__); printf(__VA_ARGS__); printf("\n"); } } while (0)

#define CHIP PD_GBA_SLOT_CHIP
#define CLOCK 16
static uint8_t before[CHIP + CLOCK], after[CHIP + CLOCK], chip[CHIP], out[PD_SAVE_MAX_SIZE], erased[CHIP];

static void put16(uint8_t* p, unsigned v) { p[0] = (uint8_t) v; p[1] = (uint8_t) (v >> 8); }
static void put32(uint8_t* p, uint32_t v) { put16(p, v & 0xFFFF); put16(p + 2, v >> 16); }

// A new game's save, both halves written, the newer one in [newer] with [counter]; [seed] fills the name and the clock after it.
static void made_up(uint8_t* flash, const struct pd_save_layout* f, uint32_t counter, int newer, int seed) {
    memset(flash, 0xFF, CHIP);
    memset(flash + CHIP, seed, CLOCK);
    for (int slot = 0; slot < 2; slot++)
        for (int id = 0; id < 14; id++) {
            uint8_t* s = flash + (slot * 14 + id) * 0x1000;
            memset(s, 0, 0x1000);
            int size = id == 0 ? f->block2Size : id <= 4 ? f->block1Size - (id - 1) * 0xF80 : PD_SAVE_STORAGE - (id - 5) * 0xF80;
            if (size > 0xF80) size = 0xF80;
            if (id == 0) {
                memset(s, 0xBB + seed, 7);
                s[7] = 0xFF;
                put32(s + 0xAC, 0x12345678);
            }
            if (id == 1) put32(s + f->moneyOff, 0x12345678); // no money, under the key
            uint32_t sum = 0;
            for (int i = 0; i < size; i += 4) sum += (uint32_t) s[i] | (uint32_t) s[i + 1] << 8 | (uint32_t) s[i + 2] << 16 | (uint32_t) s[i + 3] << 24;
            put16(s + 0xFF4, (unsigned) id);
            put16(s + 0xFF6, (sum >> 16) + sum);
            put32(s + 0xFF8, 0x08012025);
            put32(s + 0xFFC, slot == newer ? counter : counter - 1);
        }
}

static void games(void) {
    static const char* const LOOK[] = {"ADAE", "APAD", "CPUE", "IPKE", "IPGF"};
    static const char* const NOT[] = {"IRBO", "IREO", "BPEE", "ADA", ""};
    for (int i = 0; i < 5; i++) {
        CHECK(pd_gba_slot_looks(LOOK[i]), "%s looks", LOOK[i]);
        CHECK(!pd_gba_slot_looks(NOT[i]), "%s doesn't look", NOT[i]);
    }
    CHECK(!pd_gba_slot_looks(NULL), "no code");
    CHECK(pd_gba_slot_same_language("IPKE", "BPEE"), "English");
    CHECK(pd_gba_slot_same_language("CPUP", "BPRE"), "European English");
    CHECK(pd_gba_slot_same_language("IPKD", "BPED"), "German");
    CHECK(!pd_gba_slot_same_language("IPKE", "BPED"), "English and German");
    CHECK(!pd_gba_slot_same_language("IPKJ", "BPEE"), "Japanese and English");
    CHECK(!pd_gba_slot_same_language("IPKE", "") && !pd_gba_slot_same_language(NULL, "BPEE"), "no code");
}

static void writes(const struct pd_save_layout* f) {
    made_up(before, f, 4, 0, 1);
    made_up(after, f, 5, 1, 2);
    CHECK(pd_gba_slot_chip(before, sizeof before, f, chip) && !memcmp(chip, before, CHIP), "a sound save is the chip");
    CHECK(pd_gba_slot_updated(before, sizeof before, f, after, CHIP, out), "the DS game's write goes in");
    CHECK(!memcmp(out, after, CHIP), "as it wrote it");
    CHECK(!memcmp(out + CHIP, before + CHIP, CLOCK), "the clock after it stays");
    CHECK(!pd_gba_slot_updated(before, sizeof before, f, erased, CHIP, out), "an erased chip");
    CHECK(!pd_gba_slot_updated(before, sizeof before, f, after, CHIP / 2, out), "half a chip");
    CHECK(!pd_gba_slot_updated(before, sizeof before, f, NULL, CHIP, out), "no chip");
    // Not this game's save: an erased chip, and nothing the DS game does to it reaches the file.
    const struct { const uint8_t* file; size_t len; } BAD[] = {{NULL, 0}, {before, 0}, {before, 0x8000}, {before, 0x10000}, {erased, CHIP}};
    for (int i = 0; i < 5; i++) {
        memset(chip, 0, sizeof chip);
        CHECK(!pd_gba_slot_chip(BAD[i].file, BAD[i].len, f, chip) && !memcmp(chip, erased, CHIP), "bad file %d: an erased chip", i);
        CHECK(!pd_gba_slot_updated(BAD[i].file, BAD[i].len, f, after, CHIP, out), "bad file %d: never written", i);
    }
    CHECK(!pd_gba_slot_chip(before, sizeof before, NULL, chip), "a game with no layout");
}

static size_t read_file(const char* path, uint8_t* to, size_t room) {
    FILE* f = fopen(path, "rb");
    const size_t n = f ? fread(to, 1, room, f) : 0;
    if (f) fclose(f);
    return n;
}
static int boxed(const uint8_t* bytes, size_t len, const struct pd_save_layout* f) {
    static struct pd_save s;
    struct pd_mon m;
    int n = 0;
    if (pd_save_parse(&s, bytes, len, f)) return -1;
    for (int box = 0; box < 14; box++)
        for (int at = 0; at < 30; at++) n += pd_save_box_mon(&s, box, at, &m);
    return n;
}
static void real(char* arg) {
    static uint8_t a[PD_SAVE_MAX_SIZE], b[PD_SAVE_MAX_SIZE];
    char *from = strchr(arg, '='), *to = from ? strchr(from + 1, '=') : NULL;
    if (!to) { CHECK(false, "CODE=before=after: %s", arg); return; }
    *from++ = *to++ = 0;
    const struct pd_save_layout* f = pd_save_layout_for(arg);
    const size_t n = read_file(from, a, sizeof a), m = read_file(to, b, sizeof b);
    if (!n || !m) { printf("skipped, not here: %s\n", n ? to : from); return; }
    CHECK(m == n && pd_gba_slot_updated(a, n, f, b, CHIP, out) && !memcmp(out, b, n), "%s: the file is the chip, with what was after it", to);
    CHECK(boxed(a, n, f) - boxed(b, m, f) == 6, "%s: %d boxed, then %d", to, boxed(a, n, f), boxed(b, m, f));
}

int main(int argc, char** argv) {
    memset(erased, 0xFF, sizeof erased);
    games();
    writes(pd_save_layout_for("BPEE"));
    for (int i = 1; i < argc; i++) real(argv[i]);
    printf("gba slot: %d failures\n", failures);
    return failures != 0;
}
