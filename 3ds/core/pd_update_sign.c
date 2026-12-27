// The checks pd_update.h names: Ed25519 (checking only) and SHA-256 in pieces. Ed25519 is TweetNaCl's crypto_sign_open (public
// domain; Bernstein, van Gastel, Janssen, Lange, Schwabe, Smetsers), as the app's kits/Ed25519.kt is, and like that one it also
// refuses an S at or past the group order.
#include "pd_update.h"

#include <string.h>

typedef int64_t gf[16];
static const gf GF0, GF1 = { 1 },
    D = { 0x78a3, 0x1359, 0x4dca, 0x75eb, 0xd8ab, 0x4141, 0x0a4d, 0x0070, 0xe898, 0x7779, 0x4079, 0x8cc7, 0xfe73, 0x2b6f, 0x6cee, 0x5203 },
    D2 = { 0xf159, 0x26b2, 0x9b94, 0xebd6, 0xb156, 0x8283, 0x149a, 0x00e0, 0xd130, 0xeef3, 0x80f2, 0x198e, 0xfce7, 0x56df, 0xd9dc, 0x2406 },
    X = { 0xd51a, 0x8f25, 0x2d60, 0xc956, 0xa7b2, 0x9525, 0xc760, 0x692c, 0xdc5c, 0xfdd6, 0xe231, 0xc0a4, 0x53fe, 0xcd6e, 0x36d3, 0x2169 },
    Y = { 0x6658, 0x6666, 0x6666, 0x6666, 0x6666, 0x6666, 0x6666, 0x6666, 0x6666, 0x6666, 0x6666, 0x6666, 0x6666, 0x6666, 0x6666, 0x6666 },
    I = { 0xa0b0, 0x4a0e, 0x1b27, 0xc4ee, 0xe478, 0xad2f, 0x1806, 0x2f43, 0xd7a7, 0x3dfb, 0x0099, 0x2b4d, 0xdf0b, 0x4fc1, 0x2480, 0x2b83 };
static const int64_t L[32] = { 0xed, 0xd3, 0xf5, 0x5c, 0x1a, 0x63, 0x12, 0x58, 0xd6, 0x9c, 0xf7, 0xa2, 0xde, 0xf9, 0xde, 0x14,
                               0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0x10 };

// --- SHA-512 ---

static const uint64_t K512[80] = {
    0x428a2f98d728ae22u, 0x7137449123ef65cdu, 0xb5c0fbcfec4d3b2fu, 0xe9b5dba58189dbbcu, 0x3956c25bf348b538u, 0x59f111f1b605d019u,
    0x923f82a4af194f9bu, 0xab1c5ed5da6d8118u, 0xd807aa98a3030242u, 0x12835b0145706fbeu, 0x243185be4ee4b28cu, 0x550c7dc3d5ffb4e2u,
    0x72be5d74f27b896fu, 0x80deb1fe3b1696b1u, 0x9bdc06a725c71235u, 0xc19bf174cf692694u, 0xe49b69c19ef14ad2u, 0xefbe4786384f25e3u,
    0x0fc19dc68b8cd5b5u, 0x240ca1cc77ac9c65u, 0x2de92c6f592b0275u, 0x4a7484aa6ea6e483u, 0x5cb0a9dcbd41fbd4u, 0x76f988da831153b5u,
    0x983e5152ee66dfabu, 0xa831c66d2db43210u, 0xb00327c898fb213fu, 0xbf597fc7beef0ee4u, 0xc6e00bf33da88fc2u, 0xd5a79147930aa725u,
    0x06ca6351e003826fu, 0x142929670a0e6e70u, 0x27b70a8546d22ffcu, 0x2e1b21385c26c926u, 0x4d2c6dfc5ac42aedu, 0x53380d139d95b3dfu,
    0x650a73548baf63deu, 0x766a0abb3c77b2a8u, 0x81c2c92e47edaee6u, 0x92722c851482353bu, 0xa2bfe8a14cf10364u, 0xa81a664bbc423001u,
    0xc24b8b70d0f89791u, 0xc76c51a30654be30u, 0xd192e819d6ef5218u, 0xd69906245565a910u, 0xf40e35855771202au, 0x106aa07032bbd1b8u,
    0x19a4c116b8d2d0c8u, 0x1e376c085141ab53u, 0x2748774cdf8eeb99u, 0x34b0bcb5e19b48a8u, 0x391c0cb3c5c95a63u, 0x4ed8aa4ae3418acbu,
    0x5b9cca4f7763e373u, 0x682e6ff3d6b2b8a3u, 0x748f82ee5defb2fcu, 0x78a5636f43172f60u, 0x84c87814a1f0ab72u, 0x8cc702081a6439ecu,
    0x90befffa23631e28u, 0xa4506cebde82bde9u, 0xbef9a3f7b2c67915u, 0xc67178f2e372532bu, 0xca273eceea26619cu, 0xd186b8c721c0c207u,
    0xeada7dd6cde0eb1eu, 0xf57d4f7fee6ed178u, 0x06f067aa72176fbau, 0x0a637dc5a2c898a6u, 0x113f9804bef90daeu, 0x1b710b35131c471bu,
    0x28db77f523047d84u, 0x32caab7b40c72493u, 0x3c9ebe0a15c9bebcu, 0x431d67c49c100d4cu, 0x4cc5d4becb3e42b6u, 0x597f299cfc657e2au,
    0x5fcb6fab3ad6faecu, 0x6c44198c4a475817u,
};
struct sha512 { uint64_t h[8], n; uint8_t block[128]; };

static uint64_t ror64(uint64_t v, int n) { return v >> n | v << (64 - n); }
static void block512(uint64_t h[8], const uint8_t* p) {
    uint64_t w[16], s[8];
    for (int i = 0; i < 16; i++) {
        w[i] = 0;
        for (int b = 0; b < 8; b++)
            w[i] = w[i] << 8 | p[8 * i + b];
    }
    memcpy(s, h, sizeof s);
    for (int i = 0; i < 80; i++) {
        if (i >= 16) {
            const uint64_t a = w[(i + 1) & 15], e = w[(i + 14) & 15];
            w[i & 15] += w[(i + 9) & 15] + (ror64(a, 1) ^ ror64(a, 8) ^ a >> 7) + (ror64(e, 19) ^ ror64(e, 61) ^ e >> 6);
        }
        const uint64_t t1 = s[7] + (ror64(s[4], 14) ^ ror64(s[4], 18) ^ ror64(s[4], 41)) + ((s[4] & s[5]) ^ (~s[4] & s[6])) + K512[i] + w[i & 15];
        const uint64_t t2 = (ror64(s[0], 28) ^ ror64(s[0], 34) ^ ror64(s[0], 39)) + ((s[0] & s[1]) ^ (s[0] & s[2]) ^ (s[1] & s[2]));
        memmove(s + 1, s, 7 * sizeof *s);
        s[4] += t1;
        s[0] = t1 + t2;
    }
    for (int i = 0; i < 8; i++)
        h[i] += s[i];
}
static void start512(struct sha512* s) {
    static const uint64_t H[8] = { 0x6a09e667f3bcc908u, 0xbb67ae8584caa73bu, 0x3c6ef372fe94f82bu, 0xa54ff53a5f1d36f1u,
                                   0x510e527fade682d1u, 0x9b05688c2b3e6c1fu, 0x1f83d9abfb41bd6bu, 0x5be0cd19137e2179u };
    memcpy(s->h, H, sizeof H);
    s->n = 0;
}
static void add512(struct sha512* s, const uint8_t* p, size_t n) {
    for (; n; n--) {
        s->block[s->n++ & 127] = *p++;
        if (!(s->n & 127))
            block512(s->h, s->block);
    }
}
static void end512(struct sha512* s, uint8_t out[64]) {
    const uint64_t bits = s->n * 8;
    add512(s, (const uint8_t*) "\x80", 1);
    while ((s->n & 127) != 112)
        add512(s, (const uint8_t*) "", 1);
    uint8_t len[16] = { 0 }; // 128 bits of it: the top half is 0 here, but it takes its room
    for (int i = 0; i < 8; i++)
        len[8 + i] = (uint8_t) (bits >> (56 - 8 * i));
    add512(s, len, 16);
    for (int i = 0; i < 64; i++)
        out[i] = (uint8_t) (s->h[i / 8] >> (56 - 8 * (i & 7)));
}

// --- the field ---

static void car(gf o) {
    for (int i = 0; i < 16; i++) {
        o[i] += 1LL << 16;
        const int64_t c = o[i] >> 16;
        if (i < 15)
            o[i + 1] += c - 1;
        else
            o[0] += c - 1 + 37 * (c - 1);
        o[i] -= c * 65536;
    }
}
static void sel(gf p, gf q, int b) {
    const int64_t c = ~((int64_t) b - 1);
    for (int i = 0; i < 16; i++) {
        const int64_t t = c & (p[i] ^ q[i]);
        p[i] ^= t;
        q[i] ^= t;
    }
}
static void pack25519(uint8_t o[32], const gf n) {
    gf m, t;
    memcpy(t, n, sizeof t);
    car(t), car(t), car(t);
    for (int j = 0; j < 2; j++) {
        m[0] = t[0] - 0xffed;
        for (int i = 1; i < 15; i++) {
            m[i] = t[i] - 0xffff - ((m[i - 1] >> 16) & 1);
            m[i - 1] &= 0xffff;
        }
        m[15] = t[15] - 0x7fff - ((m[14] >> 16) & 1);
        const int b = (int) ((m[15] >> 16) & 1);
        m[14] &= 0xffff;
        sel(t, m, 1 - b);
    }
    for (int i = 0; i < 16; i++) {
        o[2 * i] = (uint8_t) (t[i] & 0xff);
        o[2 * i + 1] = (uint8_t) (t[i] >> 8);
    }
}
static bool neq(const gf a, const gf b) {
    uint8_t c[32], d[32];
    pack25519(c, a), pack25519(d, b);
    return memcmp(c, d, 32) != 0;
}
static int par(const gf a) {
    uint8_t d[32];
    pack25519(d, a);
    return d[0] & 1;
}
static void unpack25519(gf o, const uint8_t n[32]) {
    for (int i = 0; i < 16; i++)
        o[i] = n[2 * i] + ((int64_t) n[2 * i + 1] << 8);
    o[15] &= 0x7fff;
}
static void A(gf o, const gf a, const gf b) { for (int i = 0; i < 16; i++) o[i] = a[i] + b[i]; }
static void Z(gf o, const gf a, const gf b) { for (int i = 0; i < 16; i++) o[i] = a[i] - b[i]; }
static void M(gf o, const gf a, const gf b) {
    int64_t t[31] = { 0 };
    for (int i = 0; i < 16; i++)
        for (int j = 0; j < 16; j++)
            t[i + j] += a[i] * b[j];
    for (int i = 0; i < 15; i++)
        t[i] += 38 * t[i + 16];
    memcpy(o, t, sizeof(gf));
    car(o), car(o);
}
static void inv25519(gf o, const gf i) {
    gf c;
    memcpy(c, i, sizeof c);
    for (int a = 253; a >= 0; a--) {
        M(c, c, c);
        if (a != 2 && a != 4)
            M(c, c, i);
    }
    memcpy(o, c, sizeof c);
}
static void pow2523(gf o, const gf i) {
    gf c;
    memcpy(c, i, sizeof c);
    for (int a = 250; a >= 0; a--) {
        M(c, c, c);
        if (a != 1)
            M(c, c, i);
    }
    memcpy(o, c, sizeof c);
}

// --- the curve ---

static void add(gf p[4], gf q[4]) {
    gf a, b, c, d, t, e, f, g, h;
    Z(a, p[1], p[0]), Z(t, q[1], q[0]), M(a, a, t);
    A(b, p[0], p[1]), A(t, q[0], q[1]), M(b, b, t);
    M(c, p[3], q[3]), M(c, c, D2);
    M(d, p[2], q[2]), A(d, d, d);
    Z(e, b, a), Z(f, d, c), A(g, d, c), A(h, b, a);
    M(p[0], e, f), M(p[1], h, g), M(p[2], g, f), M(p[3], e, h);
}
static void cswap(gf p[4], gf q[4], int b) {
    for (int i = 0; i < 4; i++)
        sel(p[i], q[i], b);
}
static void pack(uint8_t r[32], gf p[4]) {
    gf tx, ty, zi;
    inv25519(zi, p[2]);
    M(tx, p[0], zi), M(ty, p[1], zi);
    pack25519(r, ty);
    r[31] ^= (uint8_t) (par(tx) << 7);
}
static void scalarmult(gf p[4], gf q[4], const uint8_t s[32]) {
    memcpy(p[0], GF0, sizeof(gf)), memcpy(p[1], GF1, sizeof(gf)), memcpy(p[2], GF1, sizeof(gf)), memcpy(p[3], GF0, sizeof(gf));
    for (int i = 255; i >= 0; i--) {
        const int b = (s[i / 8] >> (i & 7)) & 1;
        cswap(p, q, b);
        add(q, p);
        add(p, p);
        cswap(p, q, b);
    }
}
static void scalarbase(gf p[4], const uint8_t s[32]) {
    gf q[4];
    memcpy(q[0], X, sizeof(gf)), memcpy(q[1], Y, sizeof(gf)), memcpy(q[2], GF1, sizeof(gf));
    M(q[3], X, Y);
    scalarmult(p, q, s);
}
static bool unpackneg(gf r[4], const uint8_t p[32]) {
    gf t, chk, num, den, den2, den4, den6;
    memcpy(r[2], GF1, sizeof(gf));
    unpack25519(r[1], p);
    M(num, r[1], r[1]), M(den, num, D), Z(num, num, r[2]), A(den, r[2], den);
    M(den2, den, den), M(den4, den2, den2), M(den6, den4, den2);
    M(t, den6, num), M(t, t, den);
    pow2523(t, t);
    M(t, t, num), M(t, t, den), M(t, t, den), M(r[0], t, den);
    M(chk, r[0], r[0]), M(chk, chk, den);
    if (neq(chk, num))
        M(r[0], r[0], I);
    M(chk, r[0], r[0]), M(chk, chk, den);
    if (neq(chk, num))
        return false;
    if (par(r[0]) == p[31] >> 7)
        Z(r[0], GF0, r[0]);
    M(r[3], r[0], r[1]);
    return true;
}
static void reduce(uint8_t r[64]) {
    int64_t x[64], carry;
    for (int i = 0; i < 64; i++)
        x[i] = r[i];
    for (int i = 63; i >= 32; i--) {
        carry = 0;
        int j;
        for (j = i - 32; j < i - 12; j++) {
            x[j] += carry - 16 * x[i] * L[j - (i - 32)];
            carry = (x[j] + 128) >> 8;
            x[j] -= carry * 256;
        }
        x[j] += carry;
        x[i] = 0;
    }
    carry = 0;
    for (int j = 0; j < 32; j++) {
        x[j] += carry - (x[31] >> 4) * L[j];
        carry = x[j] >> 8;
        x[j] &= 255;
    }
    for (int j = 0; j < 32; j++)
        x[j] -= carry * L[j];
    for (int i = 0; i < 32; i++) {
        x[i + 1] += x[i] >> 8;
        r[i] = (uint8_t) (x[i] & 255);
    }
}

bool pd_ed25519_verify(const uint8_t signature[64], const uint8_t* message, size_t len, const uint8_t key[32]) {
    int below = 0; // S under the group order
    for (int i = 31; i >= 0 && !below; i--)
        below = signature[32 + i] < L[i] ? 1 : signature[32 + i] > L[i] ? -1 : 0;
    gf p[4], q[4], b[4];
    if (below != 1 || !unpackneg(q, key))
        return false;
    struct sha512 s;
    uint8_t h[64], t[32];
    start512(&s);
    add512(&s, signature, 32), add512(&s, key, 32), add512(&s, message, len);
    end512(&s, h);
    reduce(h);
    scalarmult(p, q, h);
    scalarbase(b, signature + 32);
    add(p, b);
    pack(t, p);
    return !memcmp(t, signature, 32);
}

// --- SHA-256 ---

static uint32_t ror32(uint32_t v, int n) { return v >> n | v << (32 - n); }
static void block256(uint32_t h[8], const uint8_t* p) {
    static const uint32_t K[64] = {
        0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5, 0xd807aa98, 0x12835b01, 0x243185be,
        0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174, 0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa,
        0x5cb0a9dc, 0x76f988da, 0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967, 0x27b70a85,
        0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85, 0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3,
        0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070, 0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f,
        0x682e6ff3, 0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2 };
    uint32_t w[16], s[8];
    for (int i = 0; i < 16; i++)
        w[i] = (uint32_t) p[4 * i] << 24 | (uint32_t) p[4 * i + 1] << 16 | (uint32_t) p[4 * i + 2] << 8 | p[4 * i + 3];
    memcpy(s, h, sizeof s);
    for (int i = 0; i < 64; i++) {
        if (i >= 16) {
            const uint32_t a = w[(i + 1) & 15], e = w[(i + 14) & 15];
            w[i & 15] += w[(i + 9) & 15] + (ror32(a, 7) ^ ror32(a, 18) ^ a >> 3) + (ror32(e, 17) ^ ror32(e, 19) ^ e >> 10);
        }
        const uint32_t t1 = s[7] + (ror32(s[4], 6) ^ ror32(s[4], 11) ^ ror32(s[4], 25)) + ((s[4] & s[5]) ^ (~s[4] & s[6])) + K[i] + w[i & 15];
        const uint32_t t2 = (ror32(s[0], 2) ^ ror32(s[0], 13) ^ ror32(s[0], 22)) + ((s[0] & s[1]) ^ (s[0] & s[2]) ^ (s[1] & s[2]));
        memmove(s + 1, s, 7 * sizeof *s);
        s[4] += t1;
        s[0] = t1 + t2;
    }
    for (int i = 0; i < 8; i++)
        h[i] += s[i];
}
void pd_sha256_start(struct pd_sha256* s) {
    static const uint32_t H[8] = { 0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19 };
    memcpy(s->h, H, sizeof H);
    s->n = 0;
}
void pd_sha256_add(struct pd_sha256* s, const void* data, size_t n) {
    const uint8_t* p = data;
    while (n) {
        const size_t at = s->n & 63, room = 64 - at, k = n < room ? n : room;
        if (k == 64) {
            block256(s->h, p);
        } else {
            memcpy(s->block + at, p, k);
            if (k == room)
                block256(s->h, s->block);
        }
        s->n += k, p += k, n -= k;
    }
}
void pd_sha256_hex(struct pd_sha256* s, char out[65]) {
    const uint64_t bits = s->n * 8;
    uint8_t len[8];
    pd_sha256_add(s, "\x80", 1);
    while ((s->n & 63) != 56)
        pd_sha256_add(s, "", 1);
    for (int i = 0; i < 8; i++)
        len[i] = (uint8_t) (bits >> (56 - 8 * i));
    pd_sha256_add(s, len, 8);
    for (int i = 0; i < 64; i++)
        out[i] = "0123456789abcdef"[s->h[i / 8] >> (28 - 4 * (i & 7)) & 15];
    out[64] = 0;
}
