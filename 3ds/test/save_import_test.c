// pd_save_import.c: a save in the shapes other emulators give it comes out as the plain one, and nothing else gets in.
// Made-up saves always run; real ones are given as CODE:retail=path or CODE:hack=path (none are in the repo).
//
// cases=FOLDER holds it to what the app's Kotlin made of the same files.
//
//   build/pd_save_import_test BPRE:retail=<FireRed .sav> BPEE:hack=<a hack's .sav> ...
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../core/pd_save.h"
#include "../core/pd_save_import.h"

static int failures, reals;
#define CHECK(c, ...) do { if (!(c)) { failures++; printf("FAIL %s:%d: ", __FILE__, __LINE__); printf(__VA_ARGS__); printf("\n"); } } while (0)

#define FLASH 0x20000
#define ROOM (1024 * 1024)
static uint8_t file[ROOM], out[PD_SAVE_IMPORT_MAX], flash[FLASH];
static size_t outLen;

static void put16(uint8_t* p, unsigned v) { p[0] = (uint8_t) v; p[1] = (uint8_t) (v >> 8); }
static void put32(uint8_t* p, uint32_t v) { put16(p, v & 0xFFFF); put16(p + 2, v >> 16); }

static struct pd_save_import_rom rom_of(const char* code, bool retail) {
    struct pd_save_import_rom r = { "", retail };
    memcpy(r.code, code, 4);
    return r;
}
static enum pd_save_import take(const char* code, bool retail, size_t len) {
    struct pd_save_import_rom r = rom_of(code, retail);
    memset(out, 0xAA, sizeof out);
    return pd_save_import_gba(file, len, &r, out, &outLen);
}

// A new game's save: no Pokémon yet, the kind's word at 0xAC (Emerald's key), one or both slots written.
static void made_up(const char* code, uint32_t kind, bool second) {
    const struct pd_save_layout* f = pd_save_layout_for(code);
    memset(flash, 0xFF, sizeof flash);
    for (int slot = 0; slot < (second ? 2 : 1); slot++)
        for (int id = 0; id < 14; id++) {
            uint8_t* s = flash + (slot * 14 + id) * 0x1000;
            memset(s, 0, 0x1000);
            int size = id == 0 ? f->block2Size : id <= 4 ? f->block1Size - (id - 1) * 0xF80 : PD_SAVE_STORAGE - (id - 5) * 0xF80;
            if (size > 0xF80) size = 0xF80;
            if (id == 0) put32(s + 0xAC, kind);
            if (id == 1 && f->kind == PD_SAVE_EMERALD) put32(s + f->moneyOff, kind); // no money, under the key
            uint32_t sum = 0;
            for (int i = 0; i < size; i += 4) sum += (uint32_t) s[i] | (uint32_t) s[i + 1] << 8 | (uint32_t) s[i + 2] << 16 | (uint32_t) s[i + 3] << 24;
            put16(s + 0xFF4, (unsigned) id);
            put16(s + 0xFF6, (sum >> 16) + sum);
            put32(s + 0xFF8, 0x08012025);
            put32(s + 0xFFC, (uint32_t) (slot + 2));
        }
}

// [flash] with [front] bytes before and [behind] after, in [file].
static size_t wrapped(size_t front, size_t behind) {
    memset(file, 0x5C, sizeof file);
    memcpy(file + front, flash, FLASH);
    return front + FLASH + behind;
}
static bool is_flash(void) { return outLen == FLASH && !memcmp(out, flash, FLASH); }

// Every shape of [flash], which is [code]'s.
static void shapes(const char* name, const char* code, bool retail) {
    CHECK(take(code, retail, wrapped(0, 0)) == PD_SAVE_IMPORT_OK && is_flash(), "%s: plain", name);
    CHECK(take(code, retail, wrapped(0, 16)) == PD_SAVE_IMPORT_OK && outLen == FLASH + 16 && !memcmp(out, file, outLen), "%s: mGBA's clock stays", name);
    static const size_t BEHIND[] = { 4, 44, 48, 0x2000, 0x10000 };
    for (size_t i = 0; i < sizeof(BEHIND) / sizeof(*BEHIND); i++)
        CHECK(take(code, retail, wrapped(0, BEHIND[i])) == PD_SAVE_IMPORT_OK && is_flash(), "%s: %zu bytes behind", name, BEHIND[i]);
    static const size_t FRONT[] = { 1, 16, 0x5D, 0x430, 0xFFF }; // 0x5D: a GameShark export's, as its titles make it; 0x430: an SP one's
    for (size_t i = 0; i < sizeof(FRONT) / sizeof(*FRONT); i++)
        CHECK(take(code, retail, wrapped(FRONT[i], 4)) == PD_SAVE_IMPORT_OK && is_flash(), "%s: %zu bytes before", name, FRONT[i]);
    size_t two = wrapped(0, FLASH);
    memcpy(file + FLASH, flash, FLASH);
    CHECK(take(code, retail, two) == PD_SAVE_IMPORT_OTHER && !outLen, "%s: two saves in one file", name);
    CHECK(take(code, retail, 0x8000) == PD_SAVE_IMPORT_OTHER, "%s: cut to 32 KB", name);
}

static void real(char* arg) {
    char* path = strchr(arg, '=');
    if (!path) return;
    *path++ = 0;
    bool retail = strstr(arg, ":retail") != NULL;
    FILE* f = fopen(path, "rb");
    if (!f) { printf("skipped: %s\n", path); return; }
    size_t n = fread(file, 1, sizeof file, f);
    fclose(f);
    reals++;
    const char* name = strrchr(path, '/') ? strrchr(path, '/') + 1 : path;
    static uint8_t whole[ROOM];
    memcpy(whole, file, n);
    bool blank = true;
    for (size_t i = 0; i < n && i < FLASH; i++) blank &= file[i] == 0xFF;
    if (blank) {
        CHECK(take(arg, retail, n) == PD_SAVE_IMPORT_OTHER, "%s is blank", name);
        return;
    }
    CHECK(take(arg, retail, n) == PD_SAVE_IMPORT_OK && outLen == n && !memcmp(out, whole, n), "%s as it is", name);
    if (!retail) return;
    memcpy(flash, whole, FLASH);
    shapes(name, arg, true);
    static const char* const CODES[] = { "AXVE", "BPEE", "BPRE" };
    memcpy(file, flash, FLASH);
    for (int i = 0; i < 3; i++) {
        bool same = pd_save_layout_for(CODES[i]) == pd_save_layout_for(arg);
        CHECK((take(CODES[i], true, FLASH) == PD_SAVE_IMPORT_OK) == same, "%s in %s", name, CODES[i]);
    }
    // One half alone reads when that half has a whole slot, and says so.
    enum pd_save_import half = take(arg, true, FLASH / 2);
    CHECK(half != PD_SAVE_IMPORT_OK, "%s: its first half isn't all of it", name);
    if (half == PD_SAVE_IMPORT_HALF) CHECK(outLen == FLASH && !memcmp(out, flash, FLASH / 2) && out[FLASH - 1] == 0xFF, "%s: the first half", name);
}

static uint32_t crc32_of(const uint8_t* p, size_t n) {
    uint32_t c = 0xFFFFFFFFu;
    for (size_t i = 0; i < n; i++) {
        c ^= p[i];
        for (int b = 0; b < 8; b++) c = c >> 1 ^ (0xEDB88320u & (0u - (c & 1)));
    }
    return ~c;
}

// What the app's GbaSaveImportRealTest wrote (GBA_IMPORT_OUT): file, code, retail, the answer, the CRC of what came out.
static void same_as_app(const char* dir) {
    char path[4096], line[512], name[256], code[8];
    snprintf(path, sizeof path, "%s/cases.tsv", dir);
    FILE* list = fopen(path, "r");
    CHECK(list, "no %s", path);
    int retail, answer, n = 0;
    unsigned crc;
    while (list && fgets(line, sizeof line, list)) {
        if (sscanf(line, "%255[^\t]\t%7[^\t]\t%d\t%d\t%x", name, code, &retail, &answer, &crc) != 5) continue;
        snprintf(path, sizeof path, "%s/%s", dir, name);
        FILE* f = fopen(path, "rb");
        size_t len = f ? fread(file, 1, sizeof file, f) : 0;
        if (f) fclose(f);
        enum pd_save_import got = take(code, retail, len);
        CHECK(len && (int) got == answer && (got == PD_SAVE_IMPORT_OTHER || crc32_of(out, outLen) == crc), "%s in %s: %d, the app says %d", name, code, got, answer);
        n++;
    }
    if (list) fclose(list);
    printf("same as the app: %d cases\n", n);
    CHECK(n, "no cases");
}

int main(int argc, char** argv) {
    static const struct { const char* code; uint32_t kind; } GAMES[] = { { "BPRE", 1 }, { "AXVE", 0 }, { "BPEE", 0x1234567 } };
    for (int g = 0; g < 3; g++) {
        made_up(GAMES[g].code, GAMES[g].kind, true);
        shapes(GAMES[g].code, GAMES[g].code, true);
        shapes("a hack", GAMES[g].code, false);
        wrapped(0, 0);
        for (int o = 0; o < 3; o++)
            CHECK((take(GAMES[o].code, true, FLASH) == PD_SAVE_IMPORT_OK) == (o == g), "%s's save in %s", GAMES[g].code, GAMES[o].code);
        CHECK(take("B24E", false, FLASH) == PD_SAVE_IMPORT_OTHER && take("BPPE", true, FLASH) == PD_SAVE_IMPORT_OTHER, "in a game of another kind");
        CHECK(take(GAMES[g].code, true, FLASH / 2) == PD_SAVE_IMPORT_HALF && outLen == FLASH && out[FLASH / 2] == 0xFF, "64 KB of 128");
        file[0x5000 + 0x20] ^= 1; // the first slot's sector 5 damaged: the second one still reads, its half doesn't
        CHECK(take(GAMES[g].code, true, FLASH) == PD_SAVE_IMPORT_OK, "one slot damaged");
        CHECK(take(GAMES[g].code, true, FLASH / 2) == PD_SAVE_IMPORT_OTHER, "a damaged half");
        file[0x13000 + 0x20] ^= 1;
        CHECK(take(GAMES[g].code, true, FLASH) == PD_SAVE_IMPORT_OTHER, "both slots damaged");
    }
    // No signature: only another kind of game takes it, by its size.
    for (size_t i = 0; i < sizeof file; i++) file[i] = (uint8_t) (i * 31 >> 3);
    CHECK(take("B24E", true, FLASH) == PD_SAVE_IMPORT_OK && outLen == FLASH, "another game's flash");
    CHECK(take("BPPE", true, 0x8000 + 48) == PD_SAVE_IMPORT_OK && outLen == 0x8000, "a clock behind 32 KB");
    CHECK(take("BPPE", true, 0x9000) == PD_SAVE_IMPORT_OTHER, "no save memory's size");
    CHECK(take("BPRE", true, FLASH) == PD_SAVE_IMPORT_OTHER, "noise in FireRed");
    memset(file, 0xFF, FLASH);
    CHECK(take("BPRE", true, FLASH) == PD_SAVE_IMPORT_OTHER && take("BPRE", false, FLASH) == PD_SAVE_IMPORT_OTHER && take("B24E", true, FLASH) == PD_SAVE_IMPORT_OTHER, "blank");
    CHECK(take("BPRE", true, 0) == PD_SAVE_IMPORT_OTHER && take("BPRE", false, 100) == PD_SAVE_IMPORT_OTHER, "next to nothing");
    for (int i = 1; i < argc; i++) strncmp(argv[i], "cases=", 6) ? real(argv[i]) : same_as_app(argv[i] + 6);
    printf("save import: %d real saves, %d failures\n", reals, failures);
    return failures != 0;
}
