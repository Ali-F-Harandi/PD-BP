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