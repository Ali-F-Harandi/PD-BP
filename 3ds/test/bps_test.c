// pd_bps.c against hand-built BPS patches (byuu's spec, the app's BpsPatchTest): every action, numbers past one byte,
// relative offsets both ways, the three CRCs and a damaged patch of each kind refused. make test-bps.
#include "../core/pd_bps.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static int failures;
#define CHECK(cond, what) do { if (!(cond)) { printf("FAIL %s:%d: %s\n", __FILE__, __LINE__, what); failures++; } } while (0)

static uint32_t crc32(const uint8_t* p, size_t n) {
    uint32_t c = 0xFFFFFFFFu;
    for (size_t i = 0; i < n; i++) {
        c ^= p[i];
        for (int k = 0; k < 8; k++) c = (c >> 1) ^ (0xEDB88320u & (0u - (c & 1u)));
    }
    return ~c;
}

struct buf { uint8_t b[4096]; size_t n; };

static void byte(struct buf* o, uint8_t v) { o->b[o->n++] = v; }

static void number(struct buf* o, uint64_t data) {
    for (;;) {
        uint8_t x = data & 0x7F;
        data >>= 7;
        if (!data) { byte(o, x | 0x80); return; }
        byte(o, x);
        data--;
    }
}

static void offset(struct buf* o, int64_t d) { number(o, (uint64_t) (d < 0 ? -d : d) << 1 | (d < 0)); }
static void action(struct buf* o, int kind, size_t length) { number(o, (uint64_t) (length - 1) << 2 | (uint64_t) kind); }
static void le32(struct buf* o, uint32_t v) { for (int i = 0; i < 4; i++) byte(o, (uint8_t) (v >> (i * 8))); }

// The footer: the source's and target's CRCs, then the patch's own over everything before it.
static void finish(struct buf* o, const uint8_t* source, size_t sourceLen, const uint8_t* target, size_t targetLen) {
    le32(o, crc32(source, sourceLen));
    le32(o, crc32(target, targetLen));
    le32(o, crc32(o->b, o->n));
}

struct mem { const uint8_t* p; size_t n; };

static long mem_read(void* ctx, long offset, void* buf, long len) {
    const struct mem* m = ctx;
    if (offset < 0 || (size_t) offset >= m->n) return 0;
    if ((size_t) (offset + len) > m->n) len = (long) (m->n - (size_t) offset);
    memcpy(buf, m->p + offset, (size_t) len);
    return len;
}

static char tmpDir[256];

// The streamed patch (pd_bps_stream) on the same bytes, [budget] bytes a step: its result, or NULL as the buffer's.
static uint8_t* stream(const uint8_t* rom, size_t romLen, const uint8_t* patch, size_t patchLen, long budget, size_t* outLen) {
    char patchPath[300], outPath[300], err[128];
    snprintf(patchPath, sizeof patchPath, "%s/p.bps", tmpDir);
    snprintf(outPath, sizeof outPath, "%s/out.bin", tmpDir);
    FILE* f = fopen(patchPath, "wb");
    fwrite(patch, 1, patchLen, f);
    fclose(f);
    static struct pd_bps_stream st;
    struct mem m = { rom, romLen };
    *outLen = 0;
    if (!pd_bps_stream_open(&st, patchPath, mem_read, &m, outPath, err, sizeof err)) return NULL;
    int r;
    while (!(r = pd_bps_stream_step(&st, budget, err, sizeof err))) {}
    // The caller checks the source's size and CRC first (pd_bps_header): done here as the library does.
    uint64_t srcSize;
    uint32_t srcCrc;
    bool forThis = pd_bps_header(patchPath, &srcSize, &srcCrc) && srcSize == romLen;
    pd_bps_stream_close(&st, r == 1);
    if (r != 1 || !forThis) {
        remove(outPath);
        f = fopen(outPath, "rb");
        CHECK(!f, "a failed stream leaves no file");
        if (f) fclose(f);
        return NULL;
    }
    f = fopen(outPath, "rb");
    fseek(f, 0, SEEK_END);
    *outLen = (size_t) ftell(f);
    fseek(f, 0, SEEK_SET);
    uint8_t* out = malloc(*outLen ? *outLen : 1);
    *outLen = fread(out, 1, *outLen, f);
    fclose(f);
    remove(outPath);
    return out;
}

static uint32_t crc32(const uint8_t* p, size_t n);

// Both patchers: the same answer, byte for byte, whatever the slices (a few bytes a step and plenty).
static uint8_t* apply(const uint8_t* rom, size_t romLen, const struct buf* patch, size_t* outLen, char* err) {
    uint8_t* whole = pd_bps_apply_buffer(rom, romLen, patch->b, patch->n, outLen, err, 128);
    for (long budget = 3; budget <= 1 << 20; budget <<= 9) {
        size_t n = 0;
        uint8_t* streamed = stream(rom, romLen, patch->b, patch->n, budget, &n);
        // The stream leaves the source's CRC to the caller: a wrong ROM is the buffer's refusal alone.
        bool wrongRom = !whole && strstr(err, "another ROM");
        if (!wrongRom) CHECK(!streamed == !whole, "the stream and the buffer agree on success");
        if (whole && streamed) CHECK(n == *outLen && !memcmp(whole, streamed, n), "the stream's bytes are the buffer's");
        free(streamed);
    }
    return whole;
}

// A real hack's patch on its ROM (BPS_REAL="<patch>|<rom>"): the stream's result equals the buffer's.
static void real_patch(void) {
    const char* spec = getenv("BPS_REAL");
    if (!spec || !strchr(spec, '|')) return;
    char patchPath[600], romPath[600];
    snprintf(patchPath, sizeof patchPath, "%.*s", (int) (strchr(spec, '|') - spec), spec);
    snprintf(romPath, sizeof romPath, "%s", strchr(spec, '|') + 1);
    FILE* f = fopen(romPath, "rb");
    FILE* g = fopen(patchPath, "rb");
    if (!f || !g) { printf("FAIL: can't open %s / %s\n", patchPath, romPath); failures++; return; }
    fseek(f, 0, SEEK_END); size_t romLen = (size_t) ftell(f); fseek(f, 0, SEEK_SET);
    fseek(g, 0, SEEK_END); size_t patchLen = (size_t) ftell(g); fseek(g, 0, SEEK_SET);
    uint8_t* rom = malloc(romLen); uint8_t* patch = malloc(patchLen);
    fread(rom, 1, romLen, f); fread(patch, 1, patchLen, g); fclose(f); fclose(g);
    char err[128];
    size_t wholeLen = 0, n = 0;
    uint8_t* whole = pd_bps_apply_buffer(rom, romLen, patch, patchLen, &wholeLen, err, sizeof err);
    uint8_t* streamed = stream(rom, romLen, patch, patchLen, 256 * 1024, &n);
    CHECK(whole && streamed && n == wholeLen && !memcmp(whole, streamed, n), "a real patch streamed as the buffer makes it");
    printf("real patch: %zu bytes, %s\n", wholeLen, whole && streamed && n == wholeLen && !memcmp(whole, streamed, n) ? "same" : "DIFFERENT");
    free(rom); free(patch); free(whole); free(streamed);
}

int main(void) {
    snprintf(tmpDir, sizeof tmpDir, "%s", getenv("TMPDIR") ? getenv("TMPDIR") : "/tmp");
    real_patch();
    uint8_t source[300];
    for (size_t i = 0; i < sizeof source; i++) source[i] = (uint8_t) (i * 7 + 3);
    // The target: 200 bytes of the source in place (SourceRead), 5 new bytes (TargetRead), 40 bytes copied from the
    // source's start (SourceCopy, offset +0), 10 copied from 20 bytes back in the source (SourceCopy, a negative offset),
    // a 50-byte run of the byte before it (TargetCopy overlapping itself), then 6 more from the target's start.
    uint8_t target[311];
    size_t t = 0;
    memcpy(target, source, 200); t = 200;
    const uint8_t fresh[5] = {0xAA, 0xBB, 0xCC, 0xDD, 0xEE};
    memcpy(target + t, fresh, 5); t += 5;
    memcpy(target + t, source, 40); t += 40;       // sourceRel 0 -> 40
    memcpy(target + t, source + 20, 10); t += 10;  // sourceRel 40 - 20 = 20 -> 30
    for (int i = 0; i < 50; i++) target[t + i] = target[t - 1]; // from one byte back: a run
    t += 50;
    memcpy(target + t, target, 6); t += 6;
    CHECK(t == sizeof target, "target built");

    struct buf p = {{0}, 0};
    memcpy(p.b, "BPS1", 4); p.n = 4;
    number(&p, sizeof source);
    number(&p, sizeof target);
    number(&p, 3);
    memcpy(p.b + p.n, "abc", 3); p.n += 3;
    action(&p, 0, 200);                  // a length that takes two bytes
    action(&p, 1, 5);
    memcpy(p.b + p.n, fresh, 5); p.n += 5;
    action(&p, 2, 40); offset(&p, 0);
    action(&p, 2, 10); offset(&p, -20);
    action(&p, 3, 50); offset(&p, 254);  // targetRel 0 -> 254, one before the write
    action(&p, 3, 6); offset(&p, -304);  // 254 + 50 = 304 -> 0
    finish(&p, source, sizeof source, target, sizeof target);

    char err[128];
    size_t outLen = 0;
    uint8_t* out = apply(source, sizeof source, &p, &outLen, err);
    CHECK(out != NULL, err);
    CHECK(out && outLen == sizeof target && !memcmp(out, target, sizeof target), "patched bytes equal the target");
    free(out);

    // The patch's own CRC covers everything but its last four bytes (the source / target CRCs included).
    struct buf bad = p;
    bad.b[bad.n - 9] ^= 1; // the target CRC
    CHECK(!apply(source, sizeof source, &bad, &outLen, err), "a changed target CRC fails the patch's CRC");
    bad = p;
    bad.b[bad.n - 1] ^= 1;
    CHECK(!apply(source, sizeof source, &bad, &outLen, err), "a changed patch CRC refused");

    // Another ROM: its size, then its CRC.
    CHECK(!apply(source, sizeof source - 1, &p, &outLen, err), "a ROM of another size refused");
    uint8_t other[sizeof source];
    memcpy(other, source, sizeof source);
    other[7] ^= 0xFF;
    CHECK(!apply(other, sizeof other, &p, &outLen, err) && strstr(err, "another ROM"), "a ROM with another CRC refused");

    // Not a patch, a cut-off patch.
    struct buf junk = p;
    junk.b[0] = 'X';
    CHECK(!apply(source, sizeof source, &junk, &outLen, err), "no BPS1 refused");
    struct buf cut = {{0}, 0};
    memcpy(cut.b, p.b, 10); cut.n = 10;
    CHECK(!apply(source, sizeof source, &cut, &outLen, err), "a cut-off patch refused");

    // Damaged actions, each with valid CRCs so only the bounds checks can stop them.
    {
        // SourceCopy before the source's start.
        struct buf q = {{0}, 0};
        uint8_t small[4] = {1, 2, 3, 4};
        memcpy(q.b, "BPS1", 4); q.n = 4;
        number(&q, 4); number(&q, 2); number(&q, 0);
        action(&q, 2, 2); offset(&q, -1);
        finish(&q, small, 4, small, 2);
        CHECK(!apply(small, 4, &q, &outLen, err), "SourceCopy before the source refused");
    }
    {
        // TargetCopy from where nothing is written yet.
        struct buf q = {{0}, 0};
        uint8_t small[4] = {1, 2, 3, 4};
        memcpy(q.b, "BPS1", 4); q.n = 4;
        number(&q, 4); number(&q, 2); number(&q, 0);
        action(&q, 3, 2); offset(&q, 0);
        finish(&q, small, 4, small, 2);
        CHECK(!apply(small, 4, &q, &outLen, err), "TargetCopy of unwritten bytes refused");
    }
    {
        // SourceRead past the source's end (the target is longer than the source).
        struct buf q = {{0}, 0};
        uint8_t small[4] = {1, 2, 3, 4};
        uint8_t big[6] = {1, 2, 3, 4, 0, 0};
        memcpy(q.b, "BPS1", 4); q.n = 4;
        number(&q, 4); number(&q, 6); number(&q, 0);
        action(&q, 0, 6);
        finish(&q, small, 4, big, 6);
        CHECK(!apply(small, 4, &q, &outLen, err), "SourceRead past the source refused");
    }
    {
        // An action longer than the target, and a TargetRead longer than the patch.
        struct buf q = {{0}, 0};
        uint8_t small[4] = {1, 2, 3, 4};
        memcpy(q.b, "BPS1", 4); q.n = 4;
        number(&q, 4); number(&q, 2); number(&q, 0);
        action(&q, 1, 3); byte(&q, 9); byte(&q, 9); byte(&q, 9);
        finish(&q, small, 4, small, 2);
        CHECK(!apply(small, 4, &q, &outLen, err), "an action past the target refused");
        struct buf r = {{0}, 0};
        memcpy(r.b, "BPS1", 4); r.n = 4;
        number(&r, 4); number(&r, 2); number(&r, 0);
        action(&r, 1, 2); byte(&r, 9);
        finish(&r, small, 4, small, 2);
        CHECK(!apply(small, 4, &r, &outLen, err), "a TargetRead past the patch refused");
    }
    {
        // Metadata longer than the patch, and a result shorter than the target size.
        struct buf q = {{0}, 0};
        uint8_t small[4] = {1, 2, 3, 4};
        memcpy(q.b, "BPS1", 4); q.n = 4;
        number(&q, 4); number(&q, 2); number(&q, 200);
        finish(&q, small, 4, small, 2);
        CHECK(!apply(small, 4, &q, &outLen, err), "metadata past the patch refused");
        struct buf r = {{0}, 0};
        memcpy(r.b, "BPS1", 4); r.n = 4;
        number(&r, 4); number(&r, 4); number(&r, 0);
        action(&r, 0, 2);
        finish(&r, small, 4, small, 4);
        CHECK(!apply(small, 4, &r, &outLen, err), "a result short of the target size refused");
    }

    if (failures) {
        printf("%d failure(s)\n", failures);
        return 1;
    }
    printf("bps: ok\n");
    return 0;
}
