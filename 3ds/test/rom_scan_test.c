// The ROM searches' shortcuts against the plain way: pd_romart's art search (the prefilter's product carried from place to
// place, runs of one word skipped) finds each blob at its first copy wherever it lies - at any alignment, over a block's
// edge, in and beside empty space - and pd_crc32 / SHA-1 in pieces come to what a byte at a time does. No ROM needed.
#include "../core/pd_romart.c"

#include "../core/pd_sha1.h"

#undef NDEBUG
#include <assert.h>

#define SIZE 0x24000u
#define BLOBS 24

static uint32_t seed = 12345;

static uint32_t rnd(void) {
    seed ^= seed << 13;
    seed ^= seed >> 17;
    return seed ^= seed << 5;
}

static uint32_t slow_crc(const uint8_t* p, size_t n) {
    uint32_t c = ~0u;
    while (n--) {
        c ^= *p++;
        for (int k = 0; k < 8; k++) c = c & 1 ? 0xEDB88320u ^ (c >> 1) : c >> 1;
    }
    return ~c;
}

int main(void) {
    static uint8_t rom[SIZE], blob[BLOBS][96];
    static struct pd_blob_sig sig[BLOBS];
    const struct pd_blob_sig* sigs[BLOBS];
    int planted = 0;
    for (int round = 0; round < 600; round++) {
        // Empty space of one byte, of one word, or noise; with stretches of the others in it.
        const uint32_t words[] = { 0, 0xFFFFFFFFu, rnd(), 0x00FF00FFu };
        for (size_t at = 0; at < SIZE;) {
            size_t len = 4 + rnd() % (round % 3 ? 0x3000 : 60);
            uint32_t w = words[rnd() % 4];
            bool noise = rnd() % 4 == 0;
            for (size_t k = 0; k < len && at < SIZE; k++, at++) rom[at] = noise ? (uint8_t) rnd() : (uint8_t) (w >> 8 * (at & 3));
        }
        for (int i = 0; i < BLOBS; i++) {
            const uint32_t size = 24 + rnd() % 72, off = rnd() % (size - 15);
            for (uint32_t k = 0; k < size; k++) blob[i][k] = (uint8_t) rnd();
            // A window that starts (or ends) in zeros or 0xFF, as palettes and tilemaps have.
            const int kind = (int) (rnd() % 5);
            if (kind == 1) memset(blob[i] + off, 0, 8);
            if (kind == 2) memset(blob[i] + off, 0xFF, 8 + rnd() % 8);
            if (kind == 3) memset(blob[i] + off + 8, 0, 8);
            if (kind == 4) memset(blob[i] + off, 0, 1 + rnd() % 15);
            // Zeros up to a block's very end, and what makes it a blob's window just past it.
            const bool edge = kind == 4 && rnd() % 2;
            const uint32_t zeros = 13 + rnd() % 3;
            if (edge) memset(blob[i] + off, 0, zeros);
            sig[i] = (struct pd_blob_sig) { .size = size, .crc = slow_crc(blob[i], size), .headOff = off, .head = head_hash(blob[i] + off),
                                            .pre = prefilter(u64le(blob[i] + off)) };
            sigs[i] = &sig[i];
            for (int copies = (int) (rnd() % 3); copies > 0; copies--) {
                // Often right on or over a block's or a piece's edge, the ROM's ends included.
                size_t at = rnd() % 2 ? rnd() % (SIZE - size) : (rnd() % (SIZE / ART_BLOCK)) * ART_BLOCK + rnd() % 64;
                if (rnd() % 16 == 0) at = rnd() % 2 ? 0 : SIZE - size;
                if (at > 32 && rnd() % 2) at -= 32;
                if (edge) at = (1 + rnd() % (SIZE / ART_BLOCK - 1)) * ART_BLOCK - zeros - off;
                if (at + size <= SIZE) memcpy(rom + at, blob[i], size);
            }
        }
        // Whatever lies where, the first place each reads whole (a later copy may have covered an earlier one).
        long want[BLOBS], got[BLOBS];
        for (int i = 0; i < BLOBS; i++) {
            want[i] = -1;
            for (size_t at = 0; at + sig[i].size <= SIZE && want[i] < 0; at++)
                if (rom[at] == blob[i][0] && !memcmp(rom + at, blob[i], sig[i].size)) want[i] = (long) at;
            planted += want[i] >= 0;
        }
        static uint8_t* out[BLOBS];
        find_blobs(rom, SIZE, sigs, BLOBS, out, got);
        for (int i = 0; i < BLOBS; i++) {
            assert(got[i] == want[i]);
            assert(want[i] < 0 ? !out[i] : !memcmp(out[i], blob[i], sig[i].size));
            free(out[i]);
        }
        // In stretches of any length, no bytes kept: the same places (pd_rom_scan.c's way).
        struct pd_art_search* s = art_begin(rom, SIZE, sigs, BLOBS, NULL, got);
        for (size_t at = 0, len; at < SIZE; at += len) {
            len = 1 + rnd() % 0x2800;
            if (len > SIZE - at) len = SIZE - at;
            art_step(s, at, at + len);
        }
        art_end(s);
        for (int i = 0; i < BLOBS; i++) assert(got[i] == want[i]);

        // Every copy of each (PLAYER LOOK's and TEXT LOOK's way), up to a cap; a signature without a size is none.
        const int cap = 1 + (int) (rnd() % 4), none = (int) (rnd() % BLOBS);
        const uint32_t noneSize = sig[none].size;
        long every[BLOBS][4], *places[BLOBS];
        int count[BLOBS];
        for (int i = 0; i < BLOBS; i++) places[i] = every[i];
        sig[none].size = 0;
        assert(pd_romart_find_all(rom, SIZE, sigs, BLOBS, places, count, cap));
        assert(count[none] == 0);
        sig[none].size = noneSize;
        for (int i = 0; i < BLOBS; i++) {
            int n = 0;
            for (size_t p = 0; p + sig[i].size <= SIZE && n < cap; p++) {
                if (rom[p] != blob[i][0] || memcmp(rom + p, blob[i], sig[i].size)) continue;
                assert(i == none || (n < count[i] && every[i][n] == (long) p));
                n++;
            }
            assert(i == none || n == count[i]);
        }
        assert(pd_romart_find_every(rom, SIZE, &sig[none], every[none], cap) <= cap && (want[none] < 0 || every[none][0] == want[none]));
        pd_romart_stop = true; // stopped: says that it didn't look through it all
        assert(!pd_romart_find_all(rom, SIZE, sigs, BLOBS, places, count, cap));
        pd_romart_stop = false;

        const size_t at = rnd() % 64, len = rnd() % (round % 2 ? 300 : SIZE - 64), cut = len ? rnd() % len : 0;
        assert(pd_crc32(rom + at, len) == slow_crc(rom + at, len));
        assert(pd_crc32_add(pd_crc32_add(0, rom + at, cut), rom + at + cut, len - cut) == slow_crc(rom + at, len));
    }
    static const struct { const char* text; const char* hex; } shas[] = { // FIPS 180-4's own examples, and nothing
        { "", "da39a3ee5e6b4b0d3255bfef95601890afd80709" },
        { "abc", "a9993e364706816aba3e25717850c26c9cd0d89d" },
        { "abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq", "84983e441c3bd26ebaae4aa1f95129e5e54670f1" },
    };
    for (size_t i = 0; i < sizeof(shas) / sizeof(*shas); i++) {
        struct pd_sha1 sha;
        char hex[41];
        pd_sha1_init(&sha);
        pd_sha1_update(&sha, shas[i].text, strlen(shas[i].text));
        pd_sha1_hex(&sha, hex);
        assert(!strcmp(hex, shas[i].hex));
    }
    printf("PASS ROM searches: 600 made-up ROMs, %d blobs in them, each found at its first copy\n", planted);
    return 0;
}
