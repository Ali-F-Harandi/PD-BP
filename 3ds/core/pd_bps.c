#include "pd_bps.h"

#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <limits.h>

#ifndef PATH_MAX // strict C11 on glibc leaves it out
#define PATH_MAX 4096
#endif

#define BPS_MAX_FILE (64u * 1024u * 1024u)

static uint32_t crc32(const uint8_t* p, size_t n) {
    uint32_t c = 0xFFFFFFFFu;
    for (size_t i = 0; i < n; i++) {
        c ^= p[i];
        for (int k = 0; k < 8; k++) c = (c >> 1) ^ (0xEDB88320u & (0u - (c & 1u)));
    }
    return ~c;
}

static uint32_t le32(const uint8_t* p) {
    return (uint32_t) p[0] | (uint32_t) p[1] << 8 | (uint32_t) p[2] << 16 | (uint32_t) p[3] << 24;
}

// The format's numbers: 7 bits a byte, low bits first, the last byte's top bit set, and each byte past the first adding
// one more step (so every number has one encoding). Never reads at or past [end]; false on a cut-off or too-long number.
static bool number(const uint8_t* p, size_t end, size_t* at, uint64_t* out) {
    uint64_t data = 0, shift = 1;
    while (*at < end) {
        uint8_t x = p[(*at)++];
        data += (uint64_t) (x & 0x7F) * shift;
        if (x & 0x80) {
            *out = data;
            return true;
        }
        shift <<= 7;
        data += shift;
        if (shift > (1ull << 56)) return false;
    }
    return false;
}

// A relative offset: a number whose low bit is the sign.
static bool offset(const uint8_t* p, size_t end, size_t* at, int64_t* out) {
    uint64_t data;
    if (!number(p, end, at, &data) || (data >> 1) > (uint64_t) INT64_MAX) return false;
    *out = (data & 1) ? -(int64_t) (data >> 1) : (int64_t) (data >> 1);
    return true;
}

static uint8_t* read_file(const char* path, size_t* len, char* err, size_t errLen) {
    FILE* f = fopen(path, "rb");
    if (!f) {
        snprintf(err, errLen, "Couldn't open %s", path);
        return NULL;
    }
    if (fseek(f, 0, SEEK_END) || (*len = (size_t) ftell(f)) > BPS_MAX_FILE || fseek(f, 0, SEEK_SET)) {
        fclose(f);
        snprintf(err, errLen, "%s is too big", path);
        return NULL;
    }
    uint8_t* p = malloc(*len ? *len : 1);
    if (!p || (*len && fread(p, 1, *len, f) != *len)) {
        free(p);
        fclose(f);
        snprintf(err, errLen, "Couldn't read %s", path);
        return NULL;
    }
    fclose(f);
    return p;
}

static bool write_file(const char* path, const uint8_t* p, size_t n, char* err, size_t errLen) {
    FILE* f = fopen(path, "wb");
    bool ok = f && fwrite(p, 1, n, f) == n;
    if (f && fclose(f)) ok = false;
    if (!ok) snprintf(err, errLen, "Couldn't write %s", path);
    return ok;
}

// The name of the ROM's extension, dot included, or none.
static const char* extension_of(const char* path) {
    const char* slash = strrchr(path, '/'), *back = strrchr(path, '\\');
    if (back && (!slash || back > slash)) slash = back;
    const char* dot = strrchr(slash ? slash + 1 : path, '.');
    return dot && dot != (slash ? slash + 1 : path) ? dot : NULL;
}

// "<patch without its extension><the ROM's extension>", so the patched copy is named after the patch and the library sees
// it as a ROM of the same console. [outDir] NULL or empty: the old name beside the ROM.
static void patched_name(const char* romPath, const char* patchPath, const char* outDir, char* out, size_t outLen) {
    const char* ext = extension_of(romPath);
    if (!outDir || !*outDir) {
        if (!ext) {
            snprintf(out, outLen, "%s.patched", romPath);
            return;
        }
        snprintf(out, outLen, "%.*s.patched%s", (int) (ext - romPath), romPath, ext);
        return;
    }
    const char* slash = strrchr(patchPath, '/'), *back = strrchr(patchPath, '\\');
    if (back && (!slash || back > slash)) slash = back;
    const char* name = slash ? slash + 1 : patchPath;
    const char* pdot = strrchr(name, '.');
    size_t stem = pdot && pdot != name ? (size_t) (pdot - name) : strlen(name);
    size_t n = strlen(outDir);
    snprintf(out, outLen, "%s%s%.*s%s", outDir, n && outDir[n - 1] == '/' ? "" : "/", (int) stem, name, ext ? ext : "");
}

// Finds a name that isn't taken yet: the name itself, else " (2)", " (3)" ... before the extension.
static void free_name(const char* wanted, char* out, size_t outLen) {
    FILE* f = fopen(wanted, "rb");
    if (!f) {
        snprintf(out, outLen, "%s", wanted);
        return;
    }
    fclose(f);
    const char* dot = extension_of(wanted);
    size_t stem = dot ? (size_t) (dot - wanted) : strlen(wanted);
    for (int n = 2; n < 100; n++) {
        snprintf(out, outLen, "%.*s (%d)%s", (int) stem, wanted, n, dot ? dot : "");
        f = fopen(out, "rb");
        if (!f) return;
        fclose(f);
    }
    snprintf(out, outLen, "%s", wanted);
}

uint8_t* pd_bps_apply_buffer(const uint8_t* rom, size_t romLen, const uint8_t* patch, size_t patchLen, size_t* outLen,
                             char* err, size_t errLen) {
    if (errLen) err[0] = 0;
    *outLen = 0;
    // "BPS1", three numbers (one byte each at the least), the actions, then the source, target and patch CRC32s.
    if (patchLen < 4 || memcmp(patch, "BPS1", 4)) {
        snprintf(err, errLen, "That file isn't a BPS patch");
        return NULL;
    }
    if (patchLen < 4 + 3 + 12 || crc32(patch, patchLen - 4) != le32(patch + patchLen - 4)) {
        snprintf(err, errLen, "The patch is damaged");
        return NULL;
    }
    const size_t end = patchLen - 12;
    size_t at = 4;
    uint64_t sourceSize = 0, targetSize = 0, metadataSize = 0;
    if (!number(patch, end, &at, &sourceSize) || !number(patch, end, &at, &targetSize) ||
        !number(patch, end, &at, &metadataSize) || metadataSize > end - at) {
        snprintf(err, errLen, "The patch is damaged");
        return NULL;
    }
    at += (size_t) metadataSize;
    if (sourceSize != romLen || crc32(rom, romLen) != le32(patch + end)) {
        snprintf(err, errLen, "This patch is for another ROM");
        return NULL;
    }
    if (targetSize > BPS_MAX_FILE) {
        snprintf(err, errLen, "The patched ROM would be too big");
        return NULL;
    }
    const size_t size = (size_t) targetSize;
    uint8_t* target = calloc(size ? size : 1, 1);
    if (!target) {
        snprintf(err, errLen, "Not enough memory for the patched ROM");
        return NULL;
    }
    // Each action: a number, its low 2 bits the kind, the rest the length - 1. SourceCopy / TargetCopy then carry a
    // signed offset that moves their own cursor (each starts at 0 and goes on past what it copied).
    size_t out = 0;
    int64_t sourceRel = 0, targetRel = 0;
    while (at < end) {
        uint64_t data;
        if (!number(patch, end, &at, &data)) goto damaged;
        const uint64_t length = (data >> 2) + 1;
        if (length > size - out) goto damaged;
        const size_t n = (size_t) length;
        switch (data & 3) {
        case 0: // SourceRead: the source's bytes at the same place
            if (out > romLen || n > romLen - out) goto damaged;
            memcpy(target + out, rom + out, n);
            break;
        case 1: // TargetRead: bytes from the patch
            if (n > end - at) goto damaged;
            memcpy(target + out, patch + at, n);
            at += n;
            break;
        case 2: { // SourceCopy
            int64_t d;
            if (!offset(patch, end, &at, &d)) goto damaged;
            if ((d < 0 && sourceRel < -d) || (d > 0 && (uint64_t) d > (uint64_t) romLen)) goto damaged;
            sourceRel += d;
            if ((uint64_t) sourceRel > romLen || n > romLen - (size_t) sourceRel) goto damaged;
            memcpy(target + out, rom + sourceRel, n);
            sourceRel += (int64_t) n;
            break;
        }
        default: { // TargetCopy: may overlap what it writes (a run), so byte by byte
            int64_t d;
            if (!offset(patch, end, &at, &d)) goto damaged;
            if ((d < 0 && targetRel < -d) || (d > 0 && (uint64_t) d > (uint64_t) size)) goto damaged;
            targetRel += d;
            if ((uint64_t) targetRel >= out) goto damaged;
            for (size_t i = 0; i < n; i++) target[out + i] = target[(size_t) targetRel + i];
            targetRel += (int64_t) n;
            break;
        }
        }
        out += n;
    }
    if (out != size || crc32(target, size) != le32(patch + end + 4)) {
        snprintf(err, errLen, "The patched ROM didn't check out");
        free(target);
        return NULL;
    }
    *outLen = size;
    return target;
damaged:
    snprintf(err, errLen, "The patch is damaged");
    free(target);
    return NULL;
}

bool pd_bps_apply_to(const char* romPath, const char* patchPath, const char* outDir, char* outPath, size_t outLen,
                     char* err, size_t errLen) {
    if (errLen) err[0] = 0;
    if (outLen) outPath[0] = 0;
    size_t romLen = 0, patchLen = 0;
    uint8_t* rom = read_file(romPath, &romLen, err, errLen);
    if (!rom) return false;
    uint8_t* patch = read_file(patchPath, &patchLen, err, errLen);
    if (!patch) {
        free(rom);
        return false;
    }
    bool ok = false;
    size_t targetLen = 0;
    uint8_t* target = pd_bps_apply_buffer(rom, romLen, patch, patchLen, &targetLen, err, errLen);
    if (!target) goto done;
    char wanted[PATH_MAX + 16];
    patched_name(romPath, patchPath, outDir, wanted, sizeof wanted);
    free_name(wanted, outPath, outLen);
    if (!write_file(outPath, target, targetLen, err, errLen)) {
        outPath[0] = 0;
        goto done;
    }
    ok = true;
done:
    free(target);
    free(patch);
    free(rom);
    return ok;
}

bool pd_bps_apply(const char* romPath, const char* patchPath, char* outPath, size_t outLen, char* err, size_t errLen) {
    return pd_bps_apply_to(romPath, patchPath, NULL, outPath, outLen, err, errLen);
}
// ---- The patch a slice at a time (pd_bps_stream) ----

enum { STREAM_CHECK, STREAM_APPLY, STREAM_DONE, STREAM_FAILED };

static uint32_t crcTable[256];

static void crc_table(void) {
    if (crcTable[1]) return;
    for (uint32_t i = 0; i < 256; i++) {
        uint32_t c = i;
        for (int k = 0; k < 8; k++) c = (c >> 1) ^ (0xEDB88320u & (0u - (c & 1u)));
        crcTable[i] = c;
    }
}

// The running CRC (pre-inverted: start at 0xFFFFFFFF, finish with ~).
static uint32_t crc_more(uint32_t c, const uint8_t* p, size_t n) {
    for (size_t i = 0; i < n; i++) c = crcTable[(c ^ p[i]) & 0xFF] ^ (c >> 8);
    return c;
}

bool pd_bps_header(const char* patchPath, uint64_t* sourceSize, uint32_t* sourceCrc) {
    FILE* f = fopen(patchPath, "rb");
    if (!f) return false;
    uint8_t head[64], tail[12];
    size_t n = fread(head, 1, sizeof head, f);
    long len = fseek(f, 0, SEEK_END) ? -1 : ftell(f);
    bool ok = len >= 4 + 3 + 12 && n >= 7 && !memcmp(head, "BPS1", 4) && !fseek(f, len - 12, SEEK_SET) && fread(tail, 1, 12, f) == 12;
    fclose(f);
    if (!ok) return false;
    size_t at = 4;
    uint64_t target;
    if (!number(head, n, &at, sourceSize) || !number(head, n, &at, &target)) return false;
    *sourceCrc = le32(tail);
    return true;
}

// The patch's next byte (false past its actions).
static bool pbyte(struct pd_bps_stream* st, uint8_t* b) {
    if (st->at >= st->end) return false;
    if (st->at < st->pbufAt || st->at >= st->pbufAt + st->pbufLen) {
        long want = st->end - st->at < (long) sizeof st->pbuf ? st->end - st->at : (long) sizeof st->pbuf;
        if (fseek(st->patch, st->at, SEEK_SET)) return false;
        st->pbufLen = (long) fread(st->pbuf, 1, (size_t) want, st->patch);
        st->pbufAt = st->at;
        if (st->pbufLen <= 0) return false;
    }
    *b = st->pbuf[st->at++ - st->pbufAt];
    return true;
}

static bool snumber(struct pd_bps_stream* st, uint64_t* out) {
    uint64_t data = 0, shift = 1;
    uint8_t x;
    while (pbyte(st, &x)) {
        data += (uint64_t) (x & 0x7F) * shift;
        if (x & 0x80) {
            *out = data;
            return true;
        }
        shift <<= 7;
        data += shift;
        if (shift > (1ull << 56)) return false;
    }
    return false;
}

static bool soffset(struct pd_bps_stream* st, int64_t* out) {
    uint64_t data;
    if (!snumber(st, &data) || (data >> 1) > (uint64_t) INT64_MAX) return false;
    *out = (data & 1) ? -(int64_t) (data >> 1) : (int64_t) (data >> 1);
    return true;
}

static bool flush_out(struct pd_bps_stream* st) {
    if (!st->wbufLen) return true;
    if (fseek(st->out, st->flushed, SEEK_SET) || fwrite(st->wbuf, 1, (size_t) st->wbufLen, st->out) != (size_t) st->wbufLen) return false;
    st->crc = crc_more(st->crc, st->wbuf, (size_t) st->wbufLen);
    st->flushed += st->wbufLen;
    st->wbufLen = 0;
    return true;
}

static bool emit(struct pd_bps_stream* st, const uint8_t* p, size_t n) {
    while (n) {
        size_t room = sizeof st->wbuf - (size_t) st->wbufLen, k = n < room ? n : room;
        memcpy(st->wbuf + st->wbufLen, p, k);
        st->wbufLen += (long) k;
        p += k;
        n -= k;
        st->out_ += k;
        if (st->wbufLen == (long) sizeof st->wbuf && !flush_out(st)) return false;
    }
    return true;
}

// The result's byte at [p] (already made): from the buffer not yet written, else the file.
static bool target_byte(struct pd_bps_stream* st, long p, uint8_t* b) {
    if (p >= st->flushed) {
        *b = st->wbuf[p - st->flushed];
        return true;
    }
    if (p < st->tbufAt || p >= st->tbufAt + st->tbufLen) {
        long from = p & ~(long) (sizeof st->tbuf - 1), want = st->flushed - from;
        if (want > (long) sizeof st->tbuf) want = (long) sizeof st->tbuf;
        if (fseek(st->out, from, SEEK_SET)) return false;
        st->tbufLen = (long) fread(st->tbuf, 1, (size_t) want, st->out);
        st->tbufAt = from;
        if (p >= st->tbufAt + st->tbufLen) return false;
    }
    *b = st->tbuf[p - st->tbufAt];
    return true;
}

// [n] bytes of the source from [offset].
static bool source_bytes(struct pd_bps_stream* st, long offset, uint8_t* out, long n) {
    while (n > 0) {
        if (offset < st->sbufAt || offset >= st->sbufAt + st->sbufLen) {
            long want = (long) st->sourceSize - offset;
            if (want > (long) sizeof st->sbuf) want = (long) sizeof st->sbuf;
            if (want <= 0) return false;
            st->sbufLen = st->read(st->ctx, offset, st->sbuf, want);
            st->sbufAt = offset;
            if (st->sbufLen <= 0) return false;
        }
        long k = st->sbufAt + st->sbufLen - offset;
        if (k > n) k = n;
        memcpy(out, st->sbuf + (offset - st->sbufAt), (size_t) k);
        out += k;
        offset += k;
        n -= k;
    }
    return true;
}

bool pd_bps_stream_open(struct pd_bps_stream* st, const char* patchPath, pd_bps_read_fn read, void* ctx, const char* outPath,
                        char* err, size_t errLen) {
    memset(st, 0, sizeof *st);
    crc_table();
    st->kind = -1;
    st->read = read;
    st->ctx = ctx;
    st->crc = 0xFFFFFFFFu;
    st->patch = fopen(patchPath, "rb");
    if (!st->patch || fseek(st->patch, 0, SEEK_END) || (st->patchLen = ftell(st->patch)) < 4 + 3 + 12) {
        snprintf(err, errLen, "That file isn't a BPS patch");
        pd_bps_stream_close(st, false);
        return false;
    }
    snprintf(st->path, sizeof st->path, "%s", outPath);
    st->out = fopen(outPath, "w+b");
    if (!st->out) {
        snprintf(err, errLen, "Couldn't write %s", outPath);
        pd_bps_stream_close(st, false);
        return false;
    }
    st->end = st->patchLen - 4; // the patch's own CRC covers everything before its last 4 bytes
    return true;
}

static int failed(struct pd_bps_stream* st, char* err, size_t errLen, const char* why) {
    snprintf(err, errLen, "%s", why);
    st->stage = STREAM_FAILED;
    return -1;
}

int pd_bps_stream_step(struct pd_bps_stream* st, long budget, char* err, size_t errLen) {
    if (st->stage == STREAM_DONE) return 1;
    if (st->stage == STREAM_FAILED) return -1;
    if (st->stage == STREAM_CHECK) {
        // The patch's own CRC, a slice at a time; then its header.
        uint8_t buf[16384];
        while (budget > 0 && st->at < st->end) {
            long want = st->end - st->at < (long) sizeof buf ? st->end - st->at : (long) sizeof buf;
            if (fseek(st->patch, st->at, SEEK_SET) || fread(buf, 1, (size_t) want, st->patch) != (size_t) want)
                return failed(st, err, errLen, "Couldn't read the patch");
            st->crc = crc_more(st->crc, buf, (size_t) want);
            st->at += want;
            budget -= want;
        }
        if (st->at < st->end) return 0;
        uint8_t tail[12];
        if (fseek(st->patch, st->patchLen - 12, SEEK_SET) || fread(tail, 1, 12, st->patch) != 12) return failed(st, err, errLen, "Couldn't read the patch");
        uint8_t magic[4];
        if (fseek(st->patch, 0, SEEK_SET) || fread(magic, 1, 4, st->patch) != 4 || memcmp(magic, "BPS1", 4))
            return failed(st, err, errLen, "That file isn't a BPS patch");
        if (~st->crc != le32(tail + 8)) return failed(st, err, errLen, "The patch is damaged");
        st->sourceCrc = le32(tail);
        st->targetCrc = le32(tail + 4);
        st->end = st->patchLen - 12;
        st->at = 4;
        st->pbufLen = 0;
        uint64_t metadata;
        if (!snumber(st, &st->sourceSize) || !snumber(st, &st->targetSize) || !snumber(st, &metadata) ||
            metadata > (uint64_t) (st->end - st->at))
            return failed(st, err, errLen, "The patch is damaged");
        if (st->targetSize > BPS_MAX_FILE) return failed(st, err, errLen, "The patched ROM would be too big");
        st->at += (long) metadata;
        st->crc = 0xFFFFFFFFu;
        st->stage = STREAM_APPLY;
        return 0;
    }
    const uint64_t size = st->targetSize, srcLen = st->sourceSize;
    uint8_t chunk[4096];
    while (budget > 0) {
        if (st->kind < 0) {
            if (st->at >= st->end) break;
            uint64_t data;
            if (!snumber(st, &data)) return failed(st, err, errLen, "The patch is damaged");
            st->left = (data >> 2) + 1;
            if (st->left > size - st->out_) return failed(st, err, errLen, "The patch is damaged");
            st->kind = (int) (data & 3);
            if (st->kind == 0 && (st->out_ > srcLen || st->left > srcLen - st->out_)) return failed(st, err, errLen, "The patch is damaged");
            if (st->kind == 2 || st->kind == 3) {
                int64_t d;
                if (!soffset(st, &d)) return failed(st, err, errLen, "The patch is damaged");
                int64_t* rel = st->kind == 2 ? &st->sourceRel : &st->targetRel;
                uint64_t limit = st->kind == 2 ? srcLen : size;
                if ((d < 0 && *rel < -d) || (d > 0 && (uint64_t) d > limit)) return failed(st, err, errLen, "The patch is damaged");
                *rel += d;
                if (st->kind == 2 && ((uint64_t) *rel > srcLen || st->left > srcLen - (uint64_t) *rel))
                    return failed(st, err, errLen, "The patch is damaged");
                if (st->kind == 3 && (uint64_t) *rel >= st->out_) return failed(st, err, errLen, "The patch is damaged");
            }
        }
        long n = st->left < sizeof chunk ? (long) st->left : (long) sizeof chunk;
        switch (st->kind) {
        case 0: // SourceRead
            if (!source_bytes(st, (long) st->out_, chunk, n) || !emit(st, chunk, (size_t) n)) return failed(st, err, errLen, "Couldn't read the ROM");
            break;
        case 1: // TargetRead
            for (long i = 0; i < n; i++)
                if (!pbyte(st, &chunk[i])) return failed(st, err, errLen, "The patch is damaged");
            if (!emit(st, chunk, (size_t) n)) return failed(st, err, errLen, "Couldn't write the patched ROM");
            break;
        case 2: // SourceCopy
            if (!source_bytes(st, (long) st->sourceRel, chunk, n) || !emit(st, chunk, (size_t) n)) return failed(st, err, errLen, "Couldn't read the ROM");
            st->sourceRel += n;
            break;
        default: // TargetCopy: byte by byte, as it may read what it has just written
            for (long i = 0; i < n; i++) {
                uint8_t b;
                if (!target_byte(st, (long) st->targetRel, &b) || !emit(st, &b, 1)) return failed(st, err, errLen, "Couldn't read the patched ROM");
                st->targetRel++;
            }
            break;
        }
        st->left -= (uint64_t) n;
        if (!st->left) st->kind = -1;
        budget -= n;
    }
    if (st->kind >= 0 || st->at < st->end) return 0;
    if (!flush_out(st) || fflush(st->out)) return failed(st, err, errLen, "Couldn't write the patched ROM");
    if (st->out_ != size || ~st->crc != st->targetCrc) return failed(st, err, errLen, "The patched ROM didn't check out");
    st->stage = STREAM_DONE;
    return 1;
}

int pd_bps_stream_percent(const struct pd_bps_stream* st) {
    if (st->stage == STREAM_DONE) return 100;
    if (st->stage == STREAM_CHECK) return st->end > 0 ? (int) (st->at * 10 / st->end) : 0; // the check: the first tenth
    return st->targetSize ? 10 + (int) (st->out_ * 90 / st->targetSize) : 10;
}

void pd_bps_stream_close(struct pd_bps_stream* st, bool keep) {
    if (st->patch) fclose(st->patch);
    if (st->out) fclose(st->out);
    st->patch = st->out = NULL;
    if (!keep && st->path[0]) remove(st->path);
    st->path[0] = 0;
}

void pd_bps_out_name(const char* romFile, const char* patchFile, const char* dir, char* out, size_t outLen) {
    char wanted[600];
    patched_name(romFile, patchFile, dir, wanted, sizeof wanted);
    free_name(wanted, out, outLen);
}
