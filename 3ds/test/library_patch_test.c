// PATCH A ROM in the library (pd_library_patch.c): a .bps in the host's folder, the game it's for found by size and CRC32
// among others (one of the same size, one of another), the patched game written beside them under the patch's name,
// listed and picked; a second run takes " (2)"; a damaged patch and one for no game here end with the row saying so.
// make test-library-patch.
#include "../core/pd_library_internal.h"
#include "../core/pd_bps.h"
#include "../core/pd_settings.h"
#include "../core/pd_ui.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

static int failures;
#define CHECK(cond, what) do { if (!(cond)) { printf("FAIL %s:%d: %s\n", __FILE__, __LINE__, what); failures++; } } while (0)

static char dir[256];

static long read_rom(void* ctx, const char* file, long offset, void* buf, long len) {
    (void) ctx;
    char path[600];
    snprintf(path, sizeof path, "%s/%s", dir, file);
    FILE* f = fopen(path, "rb");
    if (!f) return -1;
    long n = fseek(f, offset, SEEK_SET) ? 0 : (long) fread(buf, 1, (size_t) len, f);
    fclose(f);
    return n;
}

static uint32_t crc32(const uint8_t* p, size_t n) {
    uint32_t c = 0xFFFFFFFFu;
    for (size_t i = 0; i < n; i++) {
        c ^= p[i];
        for (int k = 0; k < 8; k++) c = (c >> 1) ^ (0xEDB88320u & (0u - (c & 1u)));
    }
    return ~c;
}

static uint8_t patch[1 << 20];
static size_t patchLen;
static void byte(uint8_t v) { patch[patchLen++] = v; }
static void number(uint64_t data) {
    for (;;) {
        uint8_t x = data & 0x7F;
        data >>= 7;
        if (!data) { byte(x | 0x80); return; }
        byte(x);
        data--;
    }
}
static void le32(uint32_t v) { for (int i = 0; i < 4; i++) byte((uint8_t) (v >> (i * 8))); }

static void write_file(const char* name, const uint8_t* p, size_t n) {
    char path[600];
    snprintf(path, sizeof path, "%s/%s", dir, name);
    FILE* f = fopen(path, "wb");
    fwrite(p, 1, n, f);
    fclose(f);
}

static uint8_t* read_file(const char* name, size_t* n) {
    char path[600];
    snprintf(path, sizeof path, "%s/%s", dir, name);
    FILE* f = fopen(path, "rb");
    if (!f) return NULL;
    fseek(f, 0, SEEK_END);
    *n = (size_t) ftell(f);
    fseek(f, 0, SEEK_SET);
    uint8_t* p = malloc(*n ? *n : 1);
    *n = fread(p, 1, *n, f);
    fclose(f);
    return p;
}

static void run(struct pd_library* l, const char* name) {
    int which = -1;
    for (int i = 0; i < l->patchCount; i++)
        if (!strcmp(l->patchNames[i], name)) which = i;
    CHECK(which >= 0, "the patch is listed");
    lib_patch_start(l, which);
    for (int i = 0; i < 100000 && lib_patch_busy(l); i++) pd_library_tick(l);
    CHECK(!lib_patch_busy(l), "it ends");
}

static bool listed(const struct pd_library* l, const char* file) {
    for (int i = 0; i < l->count; i++)
        if (!strcmp(l->games[i].file, file)) return true;
    return false;
}

int main(void) {
    snprintf(dir, sizeof dir, "%s/pd_patch_test_XXXXXX", getenv("TMPDIR") ? getenv("TMPDIR") : "/tmp");
    if (!mkdtemp(dir)) return 1;
    // Three games: the base, one of its size but other bytes (listed first), one of another size.
    enum { SIZE = 600 * 1024 };
    static uint8_t base[SIZE], decoy[SIZE], small[SIZE / 2];
    for (size_t i = 0; i < SIZE; i++) base[i] = (uint8_t) (i * 131 + (i >> 9));
    memcpy(decoy, base, SIZE);
    decoy[SIZE - 1] ^= 1;
    memcpy(small, base, sizeof small);
    write_file("a decoy.gba", decoy, SIZE);
    write_file("base.gba", base, SIZE);
    write_file("small.gba", small, sizeof small);
    // The target: the base's first 400 KB in place, new bytes, a copy from far back in the source, a run of the last byte.
    static uint8_t target[SIZE + 1000];
    size_t t = 0;
    memcpy(target, base, 400 * 1024); t = 400 * 1024;
    for (int i = 0; i < 700; i++) target[t++] = (uint8_t) (i ^ 0x5A);
    memcpy(target + t, base + 1000, 200 * 1024); t += 200 * 1024;
    for (int i = 0; i < 300; i++, t++) target[t] = target[t - 1];
    memcpy(patch, "BPS1", 4); patchLen = 4;
    number(SIZE); number(t); number(0);
    number((uint64_t) (400 * 1024 - 1) << 2 | 0);
    number((uint64_t) (700 - 1) << 2 | 1);
    for (int i = 0; i < 700; i++) byte((uint8_t) (i ^ 0x5A));
    number((uint64_t) (200 * 1024 - 1) << 2 | 2); number((uint64_t) 1000 << 1);
    number((uint64_t) (300 - 1) << 2 | 3); number((uint64_t) (t - 300 - 1) << 1);
    le32(crc32(base, SIZE)); le32(crc32(target, t)); le32(crc32(patch, patchLen));
    write_file("My Hack.bps", patch, patchLen);
    // A damaged copy, and one for a game that isn't here.
    patch[10] ^= 0xFF;
    write_file("broken.bps", patch, patchLen);
    patch[10] ^= 0xFF;
    patch[patchLen - 12] ^= 1; // the source's CRC
    write_file("for another.bps", patch, patchLen);
    write_file("not a patch.txt", patch, 10);

    static struct pd_settings settings;
    pd_settings_defaults(&settings);
    struct pd_library_host host = { .read_rom = read_rom, .patchDir = dir };
    static struct pd_library l;
    pd_library_init(&l, &settings, &host);
    const char* files[] = { "a decoy.gba", "base.gba", "small.gba" };
    for (int i = 0; i < 3; i++) l.games[l.count++].file = files[i];
    pd_library_refresh(&l);
    CHECK(l.patchCount == 3, "three .bps files listed (not the .txt)");
    CHECK(!strcmp(lib_patch_value(&l), ""), "nothing said before a patch");

    run(&l, "My Hack.bps");
    CHECK(l.patchStatus && !strcmp(l.patchStatus, "DONE"), "DONE");
    size_t n = 0;
    uint8_t* made = read_file("My Hack.gba", &n);
    CHECK(made && n == t && !memcmp(made, target, t), "the patched game, byte for byte, named after the patch");
    free(made);
    CHECK(listed(&l, "My Hack.gba"), "the patched game is in the list");
    CHECK(l.list.count && !strcmp(l.games[l.list.items[l.list.selected]].file, "My Hack.gba"), "and picked");

    run(&l, "My Hack.bps");
    made = read_file("My Hack (2).gba", &n);
    CHECK(made && n == t, "a second run keeps the first: (2)");
    free(made);

    run(&l, "broken.bps");
    CHECK(l.patchStatus && !strcmp(l.patchStatus, "DAMAGED PATCH"), "a damaged patch says so");
    CHECK(!read_file("broken.gba", &n), "and leaves no file");
    run(&l, "for another.bps");
    CHECK(l.patchStatus && !strcmp(l.patchStatus, "NO ROM FITS"), "a patch for no game here says so");
    CHECK(!read_file("for another.gba", &n), "and leaves no file");

    char cmd[600];
    snprintf(cmd, sizeof cmd, "rm -rf '%s'", dir);
    if (system(cmd)) {}
    printf(failures ? "%d failure(s)\n" : "library patch: ok\n", failures);
    return failures ? 1 : 0;
}
