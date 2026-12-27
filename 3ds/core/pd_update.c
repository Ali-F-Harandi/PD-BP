// See pd_update.h.
#include "pd_update.h"
#ifdef PD_UPDATE_TEST_KEYS // the test's own (update_test.c)
#include PD_UPDATE_TEST_KEYS
#else
#include "pd_update_keys.h"
#endif

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

// --- versions ---

static bool digit(char c) { return c >= '0' && c <= '9'; }

// The next part of a version, up to a '.' or the end of its half: its length.
static size_t part(const char* p) { return strcspn(p, ".-+"); }
static bool number(const char* p, size_t n) {
    for (size_t i = 0; i < n; i++)
        if (!digit(p[i]))
            return false;
    return n > 0 && n < 10;
}
static long value(const char* p, size_t n) { return number(p, n) ? strtol(p, NULL, 10) : 0; }

int pd_version_compare(const char* a, const char* b) {
    a += *a == 'v', b += *b == 'v';
    // The numbers: a missing one counts as 0.
    for (;;) {
        const size_t na = part(a), nb = part(b);
        const long va = value(a, na), vb = value(b, nb);
        if (va != vb)
            return va < vb ? -1 : 1;
        a += na, b += nb;
        if (*a != '.' && *b != '.')
            break;
        a += *a == '.', b += *b == '.';
    }
    // A release outranks any pre-release of the same version.
    const bool pa = *a == '-', pb = *b == '-';
    if (!pa || !pb)
        return (int) pb - (int) pa;
    a++, b++;
    for (;;) {
        const size_t na = strcspn(a, ".+"), nb = strcspn(b, ".+");
        if (!na || !nb)
            return !na && !nb ? 0 : na ? 1 : -1;
        const bool ia = number(a, na), ib = number(b, nb);
        if (ia != ib)
            return ia ? -1 : 1;
        if (ia) {
            const long va = value(a, na), vb = value(b, nb);
            if (va != vb)
                return va < vb ? -1 : 1;
        } else {
            const int d = strncmp(a, b, na < nb ? na : nb);
            if (d || na != nb)
                return d ? (d < 0 ? -1 : 1) : na < nb ? -1 : 1;
        }
        a += na, b += nb;
        a += *a == '.', b += *b == '.';
    }
}

// --- the lists ---

// What a version or a file name may hold: it goes into an address and a path.
static bool plain(const char* s) {
    if (!*s || *s == '.' || *s == '-')
        return false;
    for (; *s; s++)
        if (!digit(*s) && !(*s >= 'a' && *s <= 'z') && !(*s >= 'A' && *s <= 'Z') && *s != '.' && *s != '_' && *s != '-')
            return false;
    return true;
}

// The line at [p] of [len] bytes into [out]; how many bytes it took, its newline too. A line too long comes out empty.
static size_t line_at(const char* p, size_t len, char* out, size_t cap) {
    size_t n = 0;
    while (n < len && p[n] != '\n')
        n++;
    size_t keep = n;
    if (keep && p[keep - 1] == '\r')
        keep--;
    if (keep >= cap || memchr(p, 0, keep))
        keep = 0;
    memcpy(out, p, keep);
    out[keep] = 0;
    return n < len ? n + 1 : n;
}

bool pd_update_pick(const char* list, const char* platform, const char* current, bool betas, struct pd_update* out) {
    bool found = false;
    char line[256];
    for (size_t left = strlen(list); left;) {
        const size_t took = line_at(list, left, line, sizeof line);
        list += took, left -= took;
        struct pd_update u = { 0 };
        char channel[16], where[32];
        long long size;
        if (sscanf(line, "%15s %31s %31s %lld %95s", channel, where, u.version, &size, u.file) != 5)
            continue;
        const bool beta = !strcmp(channel, "beta");
        if ((!beta && strcmp(channel, "stable")) || (beta && !betas) || strcmp(where, platform) || size <= 0 || !plain(u.version) || !plain(u.file))
            continue;
        if (pd_version_compare(u.version, found ? out->version : current) <= 0)
            continue;
        u.size = size;
        *out = u;
        found = true;
    }
    return found;
}

static bool is_key(const uint8_t k[32]) {
    uint8_t any = 0;
    for (int i = 0; i < 32; i++)
        any |= k[i];
    return any != 0;
}

bool pd_update_can_install(void) { return is_key(PD_UPDATE_KEYS[0]); }

static int hex(char c) { return digit(c) ? c - '0' : c >= 'a' && c <= 'f' ? c - 'a' + 10 : -1; }

bool pd_update_signed_file(const char* text, size_t len, const char* signature, struct pd_update* u) {
    static const char LEAD[] = "ed25519 ";
    uint8_t sig[64];
    if (strncmp(signature, LEAD, sizeof LEAD - 1))
        return false;
    signature += sizeof LEAD - 1;
    for (int i = 0; i < 64; i++) {
        const int hi = hex(signature[2 * i]), lo = hi < 0 ? -1 : hex(signature[2 * i + 1]);
        if (lo < 0)
            return false;
        sig[i] = (uint8_t) (hi << 4 | lo);
    }
    if (signature[128 + strspn(signature + 128, "\r\n")])
        return false;
    bool ok = false;
    for (size_t k = 0; !ok && k < sizeof PD_UPDATE_KEYS / sizeof *PD_UPDATE_KEYS && is_key(PD_UPDATE_KEYS[k]); k++)
        ok = pd_ed25519_verify(sig, (const uint8_t*) text, len, PD_UPDATE_KEYS[k]);
    if (!ok)
        return false;
    // Signed: "pokedaisy-update 1", "version <v>", then "file <sha256> <size> <name>" a line.
    char line[256], v[32];
    size_t took = line_at(text, len, line, sizeof line);
    text += took, len -= took;
    if (strcmp(line, "pokedaisy-update 1"))
        return false;
    took = line_at(text, len, line, sizeof line);
    text += took, len -= took;
    if (sscanf(line, "version %31s", v) != 1 || strcmp(v, u->version))
        return false; // an older release's list, put in this one's place
    while (len) {
        char sum[65], name[96];
        long long size;
        took = line_at(text, len, line, sizeof line);
        text += took, len -= took;
        if (sscanf(line, "file %64s %lld %95s", sum, &size, name) != 3 || strcmp(name, u->file))
            continue;
        if (strlen(sum) != 64 || strspn(sum, "0123456789abcdef") != 64 || size <= 0)
            return false;
        memcpy(u->sha256, sum, sizeof sum);
        u->size = size;
        return true;
    }
    return false;
}
