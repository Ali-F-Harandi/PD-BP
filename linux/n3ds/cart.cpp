// GPL-3.0. See cart.h. Every number here is the app's (its n3ds/*.kt say how each was found).
#include "cart.h"
#include "n3ds_icons_gen.h"
#include <algorithm>
#include <cstring>
#include <functional>
#include <set>
#ifdef _WIN32
#define pd_seek _fseeki64
#define pd_tell _ftelli64
#else
#define pd_seek fseeko
#define pd_tell ftello
#endif
extern "C" {
#include "pd_tr.h"
}

namespace {
uint16_t u16(const N3dsBytes& b, size_t o) { return o + 2 <= b.size() ? uint16_t(b[o] | b[o + 1] << 8) : 0; }
uint32_t u32(const N3dsBytes& b, size_t o) { return o + 4 <= b.size() ? uint32_t(u16(b, o)) | uint32_t(u16(b, o + 2)) << 16 : 0; }
uint64_t u64(const N3dsBytes& b, size_t o) { return uint64_t(u32(b, o)) | uint64_t(u32(b, o + 4)) << 32; }
float f32(const N3dsBytes& b, size_t o) { const uint32_t v = u32(b, o); float f; std::memcpy(&f, &v, 4); return f; }
uint8_t u8(const N3dsBytes& b, size_t o) { return o < b.size() ? b[o] : 0; }
bool tag(const N3dsBytes& b, size_t o, const char* magic) { const size_t n = std::strlen(magic); return o + n <= b.size() && !std::memcmp(b.data() + o, magic, n); }
N3dsBytes slice(const N3dsBytes& b, size_t from, size_t to) { return from <= to && to <= b.size() ? N3dsBytes(b.begin() + long(from), b.begin() + long(to)) : N3dsBytes {}; }

//                                   family            ultra  -  prefix    ja  en  fr  it  de  -  es  ko
const N3dsLayout XY { N3dsFamily::XY, false, 0, "a/0/7/", {0, 3, 4, 5, 6, 7, 0, 8, 9, 0, 0}, 80, 13, 96, 34, 47, 72,
    "a/2/1/2", false, "a/2/1/8", "a/2/1/4", "a/2/1/5", "a/0/1/2", -1, 0x38, 0x1FF, "a/0/9/3", "a/0/9/4", 721, 99, 2, 6, "" };
const N3dsLayout ORAS { N3dsFamily::ORAS, false, 0, "a/0/7/", {0, 2, 3, 4, 5, 6, 0, 7, 8, 0, 0}, 98, 14, 114, 37, 51, 90,
    "a/1/8/9", true, "a/1/9/5", "a/1/9/1", "a/1/9/2", "a/0/1/3", -2, 0x38, 0x1FF, "a/0/9/1", "a/0/9/2", 721, 117, 2, 6, "" };
const N3dsLayout SM { N3dsFamily::SM, false, 0, "a/0/3/", {0, 1, 2, 3, 4, 5, 0, 6, 7, 0, 0}, 55, 113, 36, 96, 87, 67,
    "a/0/1/1", true, "a/0/1/7", "a/0/1/3", "a/0/1/4", "a/0/7/7", 0, 0x54, 0xFFFF, "a/0/6/2", "a/0/6/1", 807, 35, 116, 119, "a/2/3/4" };
const N3dsLayout USUM { N3dsFamily::SM, true, 0, "a/0/3/", {0, 1, 2, 3, 4, 5, 0, 6, 7, 0, 0}, 60, 118, 40, 101, 92, 72,
    "a/0/1/1", true, "a/0/1/7", "a/0/1/3", "a/0/1/4", "a/0/7/7", 0, 0x54, 0xFFFF, "a/0/6/2", "a/0/6/1", 807, 39, 121, 124, "a/2/3/8" };

struct MapSpec { const char* archive; const char* image; int width, height; const char* spots; int spotRecord; };
const MapSpec KALOS { "a/0/6/9", "townmap_bg1.bclim", 320, 210, "a/0/6/8", 0x40 };
const MapSpec HOENN { "a/0/6/7", "poke_navi_map.bclim", 380, 270, "a/0/6/6", 0x3C };

struct TrainerSpec { const char* trainers; const char* teams; int namesFile, countAt; std::array<int, 8> gyms; std::array<int, 5> league; };
const TrainerSpec XY_TRAINERS { "a/0/3/8", "a/0/4/0", 21, 3, {6, 76, 21, 22, 23, 24, 25, 26}, {187, 269, 270, 271, 276} };
const TrainerSpec ORAS_TRAINERS { "a/0/3/6", "a/0/3/8", 22, 7, {561, 563, 567, 569, 570, 571, 552, 572}, {553, 554, 555, 556, 557} };
const TrainerSpec* trainer_spec(const N3dsLayout* l) { return l->family == N3dsFamily::XY ? &XY_TRAINERS : l->family == N3dsFamily::ORAS ? &ORAS_TRAINERS : nullptr; }

int argb5551(uint16_t v)
{
    if (!(v & 1)) return 0;
    const auto c5 = [](int c) { return (c & 31) * 255 / 31; };
    return int(0xFF000000u | uint32_t(c5(v >> 11)) << 16 | uint32_t(c5(v >> 6)) << 8 | uint32_t(c5(v >> 1)));
}
int morton_x(int i) { return (i & 1) | ((i >> 1) & 2) | ((i >> 2) & 4); }
int morton_y(int i) { return ((i >> 1) & 1) | ((i >> 2) & 2) | ((i >> 3) & 4); }
int pow2(int v) { int n = 8; while (n < v) n *= 2; return n; }

// X / Y's and Omega Ruby / Alpha Sapphire's icons: a palette, then indices in Morton tiles over a [texW] wide texture.
N3dsPicture palette_picture(const N3dsBytes& d, int w, int h, int texW, int texH)
{
    const int n = u16(d, 2);
    if (n == 0 || n > 256 || d.size() < size_t(4 + 2 * n)) return {};
    const bool wide = n > 16;
    const size_t base = size_t(4 + 2 * n);
    N3dsPicture img { w, h, std::vector<uint32_t>(size_t(w) * h) };
    const int across = texW / 8;
    for (int t = 0; t < across * (texH / 8); ++t)
        for (int i = 0; i < 64; ++i) {
            const int byte = u8(d, wide ? base + size_t(t) * 64 + i : base + size_t(t) * 32 + i / 2);
            const int index = wide ? byte : i & 1 ? byte & 15 : byte >> 4;
            const int x = t % across * 8 + morton_x(i), y = t / across * 8 + morton_y(i);
            if (x < w && y < h && index < n) img.argb[size_t(y) * w + x] = uint32_t(argb5551(u16(d, size_t(4 + 2 * index))));
        }
    return img;
}
// Sun / Moon's: RGBA5551 stored turned, 32 pixels a row: [w] x [h] = stored[x + dx][dy - y].
N3dsPicture turned_picture(const N3dsBytes& d, int w, int h, int dx, int dy)
{
    if (d.size() < 0x28 || !tag(d, d.size() - 0x28, "FLIM") || d.size() - 0x28 < size_t(w + dx) * 64) return {};
    N3dsPicture img { w, h, std::vector<uint32_t>(size_t(w) * h) };
    for (int y = 0; y < h; ++y)
        for (int x = 0; x < w; ++x) {
            const int row = x + dx, column = dy - y, tile = row / 8 * 4 + column / 8;
            int i = 0;
            for (int bit = 0; bit < 3; ++bit) i |= ((column % 8 >> bit) & 1) << (2 * bit) | ((row % 8 >> bit) & 1) << (2 * bit + 1);
            img.argb[size_t(y) * w + x] = uint32_t(argb5551(u16(d, size_t(tile * 64 + i) * 2)));
        }
    return img;
}

struct Clim { int w, h, format; N3dsBytes data; };

void etc1_block(uint64_t word, uint32_t out[16]) // out[y * 4 + x]
{
    static const int MODIFIERS[8][2] = {{2, 8}, {5, 17}, {9, 29}, {13, 42}, {18, 60}, {24, 80}, {33, 106}, {47, 183}};
    const uint32_t hi = uint32_t(word >> 32), lo = uint32_t(word);
    int c[2][3];
    if (hi >> 1 & 1) {
        const int shift[3] = {27, 19, 11};
        for (int i = 0; i < 3; ++i) {
            const int v = hi >> shift[i] & 31;
            int d = hi >> (shift[i] - 3) & 7;
            if (d > 3) d -= 8;
            const int v2 = (v + d) & 31;
            c[0][i] = v << 3 | v >> 2;
            c[1][i] = v2 << 3 | v2 >> 2;
        }
    } else {
        const int shift[3] = {28, 20, 12};
        for (int i = 0; i < 3; ++i) {
            c[0][i] = int(hi >> shift[i] & 15) * 17;
            c[1][i] = int(hi >> (shift[i] - 4) & 15) * 17;
        }
    }
    for (int x = 0; x < 4; ++x)
        for (int y = 0; y < 4; ++y) {
            const int i = x * 4 + y;
            const int index = int(lo >> (i + 16) & 1) << 1 | int(lo >> i & 1);
            const int half = (hi & 1) ? y >= 2 : x >= 2;
            const int* m = MODIFIERS[hi >> (half ? 2 : 5) & 7];
            const int mod = index == 0 ? m[0] : index == 1 ? m[1] : index == 2 ? -m[0] : -m[1];
            uint32_t rgb = 0;
            for (int k = 0; k < 3; ++k) rgb = rgb << 8 | uint32_t(std::clamp(c[half][k] + mod, 0, 255));
            out[y * 4 + x] = rgb;
        }
}

N3dsPicture clim_picture(const Clim& c)
{
    if (c.w < 1 || c.h < 1 || c.w > 1024 || c.h > 1024) return {};
    const int sw = pow2(c.w), sh = pow2(c.h);
    N3dsPicture img { c.w, c.h, std::vector<uint32_t>(size_t(c.w) * c.h) };
    const auto put = [&](int x, int y, uint32_t argb) { if (x < c.w && y < c.h) img.argb[size_t(y) * c.w + x] = argb; };
    size_t p = 0;
    if (c.format == 10 || c.format == 11) {
        for (int ty = 0; ty < sh; ty += 8)
            for (int tx = 0; tx < sw; tx += 8)
                for (int k = 0; k < 4; ++k) {
                    uint64_t alpha = ~uint64_t(0);
                    if (c.format == 11) { if (p + 8 > c.data.size()) return img; alpha = u64(c.data, p); p += 8; }
                    if (p + 8 > c.data.size()) return img;
                    uint32_t block[16];
                    etc1_block(u64(c.data, p), block);
                    p += 8;
                    for (int y = 0; y < 4; ++y)
                        for (int x = 0; x < 4; ++x)
                            put(tx + (k & 1) * 4 + x, ty + (k >> 1) * 4 + y, uint32_t(alpha >> ((x * 4 + y) * 4) & 15) * 17 << 24 | block[y * 4 + x]);
                }
        return img;
    }
    if (c.format != 5 && c.format != 7 && c.format != 8 && c.format != 9) return {};
    const int bytes = c.format == 9 ? 4 : 2;
    const auto c5 = [](uint32_t v) { return (v & 31) * 255 / 31; };
    for (int ty = 0; ty < sh; ty += 8)
        for (int tx = 0; tx < sw; tx += 8)
            for (int i = 0; i < 64; ++i) {
                if (p + size_t(bytes) > c.data.size()) return img;
                uint32_t argb;
                const uint32_t v = bytes == 4 ? u32(c.data, p) : u16(c.data, p);
                if (c.format == 9) argb = (v & 0xFF) << 24 | (v >> 24) << 16 | (v >> 16 & 0xFF) << 8 | (v >> 8 & 0xFF);
                else if (c.format == 7) argb = uint32_t(argb5551(uint16_t(v)));
                else if (c.format == 8) argb = (v & 15) * 17 << 24 | (v >> 12 & 15) * 17 << 16 | (v >> 8 & 15) * 17 << 8 | (v >> 4 & 15) * 17;
                else argb = 0xFF000000u | c5(v >> 11) << 16 | (v >> 5 & 63) * 255 / 63 << 8 | c5(v);
                p += size_t(bytes);
                put(tx + morton_x(i), ty + morton_y(i), argb);
            }
    return img;
}

// The picture as the shared views take an icon: 32 x 32, its drawing at its own pixels standing on the bottom (a species
// icon is 40 x 30 but the drawing in it is nearly always narrower than 32), averaged down only where it's wider.
std::vector<uint32_t> icon32(const N3dsPicture& img, bool stand)
{
    if (img.argb.empty()) return {};
    int x0 = img.w, x1 = -1, y0 = img.h, y1 = -1;
    for (int y = 0; y < img.h; ++y)
        for (int x = 0; x < img.w; ++x)
            if (img.argb[size_t(y) * img.w + x] >> 24) { x0 = std::min(x0, x); x1 = std::max(x1, x); y0 = std::min(y0, y); y1 = std::max(y1, y); }
    if (x1 < 0) return {};
    const int w = x1 - x0 + 1, h = y1 - y0 + 1;
    std::vector<uint32_t> out(1024);
    if (w <= 32 && h <= 32) {
        const int left = (32 - w) / 2, top = stand ? 31 - h : (32 - h) / 2;
        for (int y = 0; y < h; ++y)
            for (int x = 0; x < w; ++x) out[size_t(std::max(0, top) + y) * 32 + left + x] = img.argb[size_t(y0 + y) * img.w + x0 + x];
        return out;
    }
    const int side = std::max(w, h), dw = w * 32 / side, dh = h * 32 / side, left = (32 - dw) / 2, top = stand ? 32 - dh : (32 - dh) / 2;
    for (int y = 0; y < dh; ++y)
        for (int x = 0; x < dw; ++x) {
            const int sx0 = x * side / 32, sx1 = std::max(sx0 + 1, std::min(w, ((x + 1) * side + 31) / 32));
            const int sy0 = y * side / 32, sy1 = std::max(sy0 + 1, std::min(h, ((y + 1) * side + 31) / 32));
            uint32_t a = 0, r = 0, g = 0, b = 0, n = 0;
            for (int sy = sy0; sy < sy1; ++sy)
                for (int sx = sx0; sx < sx1; ++sx, ++n) {
                    const uint32_t p = img.argb[size_t(y0 + std::min(sy, h - 1)) * img.w + x0 + std::min(sx, w - 1)];
                    if (p >> 24) { ++a; r += p >> 16 & 255; g += p >> 8 & 255; b += p & 255; }
                }
            if (a * 2 >= n) out[size_t(top + y) * 32 + left + x] = 0xFF000000u | r / a << 16 | g / a << 8 | b / a;
        }
    return out;
}

struct IconTable { const int16_t* plain; size_t count; const N3dsIconPair* female; size_t females; const N3dsIconPair* forms; size_t formCount; };
template<size_t A, size_t B, size_t C> IconTable table(const int16_t (&p)[A], const N3dsIconPair (&f)[B], const N3dsIconPair (&o)[C]) { return {p, A, f, B, o, C}; }
IconTable icon_table(const N3dsLayout* l)
{
    if (l->ultra) return table(n3ds_usum_plain, n3ds_usum_female, n3ds_usum_forms);
    if (l->family == N3dsFamily::SM) return table(n3ds_sm_plain, n3ds_sm_female, n3ds_sm_forms);
    if (l->family == N3dsFamily::ORAS) return table(n3ds_oras_plain, n3ds_oras_female, n3ds_oras_forms);
    return table(n3ds_xy_plain, n3ds_xy_female, n3ds_xy_forms);
}

std::string utf8(const std::vector<uint16_t>& chars)
{
    std::string out;
    for (uint16_t c : chars) {
        // The games' own male / female signs (their font's private characters).
        if (c == 0xE08E) c = 0x2642;
        if (c == 0xE08F) c = 0x2640;
        if (c < 0x80) out += char(c);
        else if (c < 0x800) { out += char(0xC0 | c >> 6); out += char(0x80 | (c & 63)); }
        else { out += char(0xE0 | c >> 12); out += char(0x80 | (c >> 6 & 63)); out += char(0x80 | (c & 63)); }
    }
    return out;
}
} // namespace

const char* const n3ds_type_names[18] = {
    "Normal", "Fighting", "Flying", "Poison", "Ground", "Rock", "Bug", "Ghost", "Steel",
    "Fire", "Water", "Grass", "Electric", "Psychic", "Ice", "Dragon", "Dark", "Fairy",
};

// Gen6Types' chart: what each attacking type hits for double, for half and not at all (A Normal ... R Fairy).
static int single_pct(int atk, int def)
{
    static const struct { const char *twice, *half, *none; } RULES[18] = {
        {"", "FI", "H"}, {"AFIOQ", "CDGNR", "H"}, {"BGL", "FIM", ""}, {"LR", "DEFH", "I"}, {"DFIJM", "GL", "C"},
        {"CGJO", "BEI", ""}, {"LNQ", "BCDHIJR", ""}, {"HN", "Q", "A"}, {"FOR", "IJKM", ""}, {"GILO", "FJKP", ""},
        {"EFJ", "KLP", ""}, {"EFK", "CDGIJLP", ""}, {"CK", "LMP", "E"}, {"BD", "IN", "Q"}, {"CELP", "IJKO", ""},
        {"P", "I", "R"}, {"HN", "BQR", ""}, {"BPQ", "DIJ", ""},
    };
    const char d = char('A' + def);
    if (std::strchr(RULES[atk].twice, d)) return 200;
    if (std::strchr(RULES[atk].half, d)) return 50;
    return std::strchr(RULES[atk].none, d) ? 0 : 100;
}
int n3ds_type_pct(int atk, int def1, int def2)
{
    if (atk < 0 || atk > 17 || def1 < 0 || def1 > 17) return 100;
    const int a = single_pct(atk, def1);
    return def2 == def1 || def2 < 0 || def2 > 17 ? a : a * single_pct(atk, def2) / 100;
}

// ---- the file formats -------------------------------------------------------------------------------------------------

N3dsTitle n3ds_title(uint64_t id)
{
    switch (id) {
    case 0x0004000000055D00ull: case 0x000400000E4C3100ull: return N3dsTitle::X; // X, X Legacy
    case 0x0004000000055E00ull: case 0x000400000E4C3200ull: return N3dsTitle::Y;
    case 0x000400000011C400ull: return N3dsTitle::OmegaRuby;
    case 0x000400000011C500ull: return N3dsTitle::AlphaSapphire;
    case 0x0004000000164800ull: return N3dsTitle::Sun;
    case 0x0004000000175E00ull: return N3dsTitle::Moon;
    case 0x00040000001B5000ull: return N3dsTitle::UltraSun;
    case 0x00040000001B5100ull: return N3dsTitle::UltraMoon;
    default: return N3dsTitle::None;
    }
}

N3dsBytes n3ds_lz11(const N3dsBytes& in)
{
    if (in.size() < 4 || in[0] != 0x11) return in;
    size_t size = u32(in, 0) >> 8, p = 4;
    if (!size) { size = u32(in, 4); p = 8; }
    if (size > (64u << 20)) return {};
    N3dsBytes out;
    out.reserve(size);
    while (out.size() < size) {
        if (p >= in.size()) return {};
        const int flags = in[p++];
        for (int bit = 7; bit >= 0 && out.size() < size; --bit) {
            if (!(flags >> bit & 1)) {
                if (p >= in.size()) return {};
                out.push_back(in[p++]);
                continue;
            }
            if (p + 2 > in.size()) return {};
            const int b0 = in[p++], kind = b0 >> 4;
            int count, high;
            if (kind == 0) {
                if (p + 2 > in.size()) return {};
                const int b1 = in[p++];
                count = ((b0 & 15) << 4 | b1 >> 4) + 0x11;
                high = b1 & 15;
            } else if (kind == 1) {
                if (p + 3 > in.size()) return {};
                const int b1 = in[p++], b2 = in[p++];
                count = ((b0 & 15) << 12 | b1 << 4 | b2 >> 4) + 0x111;
                high = b2 & 15;
            } else {
                count = kind + 1;
                high = b0 & 15;
            }
            const size_t back = size_t(high << 8 | in[p++]) + 1;
            if (back > out.size()) return {};
            for (int i = 0; i < count && out.size() < size; ++i) out.push_back(out[out.size() - back]);
        }
    }
    return out;
}

std::vector<N3dsBytes> n3ds_packed(const N3dsBytes& f)
{
    if (f.size() < 8) return {};
    const int n = u16(f, 2);
    if (4 + 4 * size_t(n + 1) > f.size()) return {};
    std::vector<N3dsBytes> out;
    for (int i = 0; i < n; ++i) out.push_back(slice(f, u32(f, size_t(4 + 4 * i)), u32(f, size_t(8 + 4 * i))));
    return out;
}

// A GARC's tables: [each](entry, its first file's start and end from the data). False when it isn't one.
static bool garc_entries(const N3dsBytes& t, const std::function<bool(int, uint32_t, uint32_t)>& each, int* count = nullptr)
{
    if (!tag(t, 0, "CRAG")) return false;
    size_t o = u32(t, 4);
    if (!tag(t, o, "OTAF")) return false;
    o += u32(t, o + 4);
    if (!tag(t, o, "BTAF")) return false;
    const uint32_t n = u32(t, o + 8);
    if (count) *count = int(n);
    size_t p = o + 12;
    for (uint32_t i = 0; i < n && p + 4 <= t.size(); ++i) {
        const uint32_t bits = u32(t, p);
        p += 4;
        uint32_t from = 0, to = 0;
        bool first = true;
        for (int bit = 0; bit < 32; ++bit)
            if (bits >> bit & 1) {
                if (first) { from = u32(t, p); to = u32(t, p + 4); first = false; }
                p += 12;
            }
        if (!each(int(i), from, to)) break;
    }
    return true;
}

std::vector<N3dsBytes> n3ds_garc(const N3dsBytes& blob)
{
    std::vector<N3dsBytes> out;
    const size_t data = u32(blob, 0x10);
    garc_entries(blob, [&](int, uint32_t from, uint32_t to) { out.push_back(slice(blob, data + from, data + to)); return true; });
    return out;
}

std::vector<std::string> n3ds_text(const N3dsBytes& f)
{
    if (f.size() < 0x10) return {};
    const int lines = u16(f, 2);
    const size_t base = u32(f, 0x0C);
    uint16_t key = 0x7C89;
    std::vector<std::string> out;
    out.reserve(size_t(lines));
    for (int i = 0; i < lines; ++i) {
        const size_t at = base + u32(f, base + 4 + size_t(i) * 8);
        const int length = u16(f, base + 8 + size_t(i) * 8);
        std::vector<uint16_t> chars, kept;
        uint16_t k = key;
        for (int j = 0; j < length && at + size_t(j) * 2 + 2 <= f.size(); ++j) {
            chars.push_back(uint16_t(u16(f, at + size_t(j) * 2) ^ k));
            k = uint16_t(k << 3 | k >> 13);
        }
        key = uint16_t(key + 0x2983);
        for (size_t j = 0; j < chars.size();) {
            if (!chars[j]) break;
            if (chars[j] == 0x10) { j += 2 + (j + 1 < chars.size() ? chars[j + 1] : 0); continue; } // a game variable
            kept.push_back(chars[j++]);
        }
        out.push_back(utf8(kept));
    }
    return out;
}

N3dsRomFs::~N3dsRomFs() { if (file) std::fclose(file); }

bool N3dsRomFs::read_at(uint64_t at, size_t n, N3dsBytes& out) const
{
    out.clear();
    if (!file || at > size || n > size - at) return false;
    out.resize(n);
    return !n || (pd_seek(file, int64_t(at), SEEK_SET) == 0 && std::fread(out.data(), 1, n, file) == n);
}

bool N3dsRomFs::open(const std::string& path)
{
    file = std::fopen(path.c_str(), "rb");
    if (!file) return false;
    pd_seek(file, 0, SEEK_END);
    size = uint64_t(pd_tell(file));
    N3dsBytes h, n, iv, l3;
    if (!read_at(0, 0x200, h)) return false;
    // A .cxi is the game's partition alone, from the file's start.
    const bool bare = tag(h, 0x100, "NCCH");
    if (!bare && !tag(h, 0x100, "NCSD")) return false;
    const uint64_t part = bare ? 0 : uint64_t(u32(h, 0x120)) * 0x200;
    if (!read_at(part, 0x200, n) || !tag(n, 0x100, "NCCH")) return false;
    title = bare ? u64(n, 0x118) : u64(h, 0x108);
    decrypted = (n[0x18F] & 4) != 0;
    if (!decrypted) return false;
    exefs = part + uint64_t(u32(n, 0x1A0)) * 0x200;
    const uint64_t romfs = part + uint64_t(u32(n, 0x1B0)) * 0x200;
    if (!read_at(romfs, 0x60, iv) || !tag(iv, 0, "IVFC")) return false;
    const uint64_t block = uint64_t(1) << (u32(iv, 0x4C) & 31);
    const uint64_t level3 = romfs + (0x60 + uint64_t(u32(iv, 8)) + block - 1) / block * block;
    if (!read_at(level3, 0x28, l3)) return false;
    data = level3 + u32(l3, 0x24);
    return read_at(level3 + u32(l3, 0x0C), u32(l3, 0x10), dirs) && read_at(level3 + u32(l3, 0x1C), u32(l3, 0x20), files);
}

static bool named(const N3dsBytes& meta, size_t o, const char* name, size_t n)
{
    if (u32(meta, o) != n * 2) return false;
    for (size_t i = 0; i < n; ++i) if (u16(meta, o + 4 + i * 2) != uint16_t(uint8_t(name[i]))) return false;
    return true;
}
bool N3dsRomFs::find(const char* path, uint64_t& at, uint64_t& length) const
{
    uint32_t dir = 0;
    for (const char* p = path;;) {
        const char* end = std::strchr(p, '/');
        const size_t n = end ? size_t(end - p) : std::strlen(p);
        if (!end) {
            for (uint32_t f = u32(dirs, dir + 0x0C); f != 0xFFFFFFFFu && f < files.size(); f = u32(files, f + 4))
                if (named(files, f + 0x1C, p, n)) {
                    at = data + u64(files, f + 8);
                    length = u64(files, f + 0x10);
                    return true;
                }
            return false;
        }
        uint32_t child = u32(dirs, dir + 8);
        while (child != 0xFFFFFFFFu && child < dirs.size() && !named(dirs, child + 0x14, p, n)) child = u32(dirs, child + 4);
        if (child >= dirs.size()) return false;
        dir = child;
        p = end + 1;
    }
}
bool N3dsRomFs::read(const char* path, N3dsBytes& out) const
{
    uint64_t at, n;
    return find(path, at, n) && n < (512u << 20) && read_at(at, size_t(n), out);
}
bool N3dsRomFs::garc_file(const char* path, int index, N3dsBytes& out) const
{
    uint64_t at, n;
    N3dsBytes head, tables;
    if (!find(path, at, n) || n < 0x1C || !read_at(at, 0x1C, head) || !tag(head, 0, "CRAG")) return false;
    const uint32_t from = u32(head, 0x10);
    if (!from || from > n || from > 0x400000 || !read_at(at, from, tables)) return false;
    bool found = false;
    garc_entries(tables, [&](int i, uint32_t a, uint32_t b) {
        if (i != index) return true;
        found = b >= a && uint64_t(from) + b <= n && read_at(at + from + a, b - a, out);
        return false;
    });
    return found;
}
bool N3dsRomFs::exe(const char* name, N3dsBytes& out) const
{
    N3dsBytes h;
    if (!read_at(exefs, 0x200, h)) return false;
    for (size_t i = 0; i < 10; ++i) {
        char now[9] = {};
        std::memcpy(now, h.data() + i * 16, 8);
        if (std::strcmp(now, name) == 0) return read_at(exefs + 0x200 + u32(h, i * 16 + 8), u32(h, i * 16 + 12), out);
    }
    return false;
}

// ---- the cart ---------------------------------------------------------------------------------------------------------

static std::vector<N3dsBytes> archive(const N3dsRomFs& fs, const char* path)
{
    N3dsBytes blob;
    return fs.read(path, blob) ? n3ds_garc(blob) : std::vector<N3dsBytes> {};
}

const char* N3dsCart::line(const std::vector<std::string>& lines, int id) const
{
    return id > 0 && size_t(id) < lines.size() && !lines[size_t(id)].empty() ? lines[size_t(id)].c_str() : "?";
}
std::string N3dsCart::flowed(const std::vector<std::string>& lines, int id)
{
    std::string out;
    if (id <= 0 || size_t(id) >= lines.size()) return out;
    for (char c : lines[size_t(id)]) {
        if (c == '\n') c = ' ';
        if (c != ' ' || (!out.empty() && out.back() != ' ')) out += c;
    }
    while (!out.empty() && out.back() == ' ') out.pop_back();
    return out;
}
const char* N3dsCart::item(int id) const
{
    return id > 0 && size_t(id) < machineNames.size() && !machineNames[size_t(id)].empty() ? machineNames[size_t(id)].c_str() : line(itemNames, id);
}
const char* N3dsCart::place(int zone) const
{
    if (zone < 0 || size_t(zone) >= zonePlaces.size()) return "?";
    const int at = zonePlaces[size_t(zone)];
    return at >= 0 && size_t(at) < placeNames.size() && !placeNames[size_t(at)].empty() ? placeNames[size_t(at)].c_str() : "?";
}
const N3dsPersonal* N3dsCart::personal(int species, int form) const
{
    if (species <= 0 || size_t(species) >= records.size()) return nullptr;
    const N3dsPersonal& base = records[size_t(species)];
    const size_t own = form > 0 && form < base.formCount && base.formStats ? size_t(base.formStats + form - 1) : size_t(species);
    return own < records.size() ? &records[own] : &base;
}
int N3dsCart::shown_id(int species, int form) const
{
    const N3dsPersonal* r = personal(species, form);
    const int own = r ? int(r - records.data()) : species;
    return own > layout->maxSpecies ? own : species;
}
const std::vector<N3dsWildTable>& N3dsCart::wild(int zone) const
{
    static const std::vector<N3dsWildTable> none;
    return zone >= 0 && size_t(zone) < wilds.size() ? wilds[size_t(zone)] : none;
}

int N3dsCart::machine_item(int i) { return i < 92 ? 328 + i : i < 95 ? 618 + i - 92 : i < 100 ? 690 + i - 95 : i == 106 ? 737 : 420 + i - 100; }
std::string N3dsCart::machine_label(int i)
{
    char text[8];
    std::snprintf(text, sizeof text, i < 100 ? "TM%02d" : "HM%02d", i < 100 ? i + 1 : i - 99);
    return text;
}

void N3dsCart::set_language(int lang)
{
    if (!layout) return;
    if (lang < 1 || lang > 10 || !layout->textArchives[size_t(lang)]) lang = 2;
    if (!speciesNames.empty() && lang == language) return;
    N3dsRomFs fs;
    if (!fs.open(path)) return;
    char archivePath[16];
    std::snprintf(archivePath, sizeof archivePath, "%s%d", layout->textPrefix, layout->textArchives[size_t(lang)]);
    const auto files = archive(fs, archivePath);
    const auto lines = [&](int file) { return size_t(file) < files.size() ? n3ds_text(files[size_t(file)]) : std::vector<std::string> {}; };
    auto names = lines(layout->speciesFile);
    if (names.size() < 600) return; // not the archive it should be: the names stay as they were
    language = lang;
    speciesNames = std::move(names);
    moveNames = lines(layout->movesFile);
    itemNames = lines(layout->itemsFile);
    abilityNames = lines(layout->abilitiesFile);
    placeNames = lines(layout->placesFile);
    categories = lines(layout->categoriesFile);
    itemDescriptions = lines(layout->itemDescriptionsFile);
    moveDescriptions = lines(layout->movesFile + (layout->family == N3dsFamily::SM ? -1 : 2));
    const bool second = title == N3dsTitle::Y || title == N3dsTitle::AlphaSapphire || title == N3dsTitle::Moon || title == N3dsTitle::UltraMoon;
    dexTexts = lines(layout->dexTextFile + (second ? 1 : 0));
    if (const TrainerSpec* spec = trainer_spec(layout)) trainerNames = lines(spec->namesFile);
    machineNames.assign(itemNames.size(), {});
    for (size_t i = 0; i < machines.size(); ++i) {
        const size_t id = size_t(machine_item(int(i)));
        if (id < itemNames.size() && machines[i] > 0 && size_t(machines[i]) < moveNames.size())
            machineNames[id] = itemNames[id] + " " + moveNames[size_t(machines[i])];
    }
}

bool N3dsCart::open(const std::string& file, bool saveTables)
{
    N3dsRomFs fs;
    if (!fs.open(file)) return false;
    title = n3ds_title(fs.title);
    titleId = fs.title;
    switch (title) {
    case N3dsTitle::X: case N3dsTitle::Y: layout = &XY; break;
    case N3dsTitle::OmegaRuby: case N3dsTitle::AlphaSapphire: layout = &ORAS; break;
    case N3dsTitle::Sun: case N3dsTitle::Moon: layout = &SM; break;
    case N3dsTitle::UltraSun: case N3dsTitle::UltraMoon: layout = &USUM; break;
    default: return false;
    }
    path = file;
    auto files = archive(fs, layout->movesPath);
    if (layout->movesPacked && !files.empty()) files = n3ds_packed(files[0]);
    for (const auto& f : files)
        moves.push_back(f.size() < 7 ? N3dsMove {} : N3dsMove {f[0], f[2], f[3], f[4] <= 100 ? f[4] : 0, f[5], int8_t(f[6])});
    for (const auto& f : archive(fs, layout->personalPath)) {
        N3dsPersonal r;
        for (size_t i = 0; i < 6; ++i) r.stats[i] = u8(f, i);
        r.type1 = u8(f, 6);
        r.type2 = u8(f, 7);
        r.catchRate = u8(f, 8);
        r.genderRatio = u8(f, 0x12);
        r.friendship = u8(f, 0x14);
        r.growth = u8(f, 0x15);
        r.eggGroup1 = u8(f, 0x16);
        r.eggGroup2 = u8(f, 0x17);
        for (size_t i = 0; i < 3; ++i) r.abilities[i] = u8(f, 0x18 + i);
        r.formStats = u16(f, 0x1C);
        r.formCount = u8(f, 0x20);
        r.heightCm = u16(f, 0x24);
        r.weightHg = u16(f, 0x26);
        for (size_t i = 0; i < 16; ++i) r.machines[i] = u8(f, 0x28 + i);
        records.push_back(r);
    }
    if (moves.size() < 500 || records.size() < 700) return false;
    formOf.assign(records.size(), {0, 0});
    for (int species = 1; species <= layout->maxSpecies && size_t(species) < records.size(); ++species) {
        const auto& r = records[size_t(species)];
        for (int form = 1; r.formStats > layout->maxSpecies && form < r.formCount; ++form)
            if (size_t(r.formStats + form - 1) < formOf.size()) formOf[size_t(r.formStats + form - 1)] = {species, form};
    }
    for (const auto& f : archive(fs, layout->levelUpPath)) {
        std::vector<N3dsLevelMove> list;
        for (size_t o = 0; o + 4 <= f.size() && u16(f, o) != 0xFFFF; o += 4) list.push_back({u16(f, o + 2), u16(f, o)});
        levelUp.push_back(std::move(list));
    }
    const size_t step = layout->family == N3dsFamily::SM ? 8 : 6;
    for (const auto& f : archive(fs, layout->evolutionPath)) {
        std::vector<N3dsEvolution> list;
        for (size_t o = 0; o + step <= f.size(); o += step)
            if (u16(f, o)) list.push_back({u16(f, o), u16(f, o + 2), u16(f, o + 4), step == 8 ? int8_t(f[o + 6]) : -1, step == 8 ? f[o + 7] : 0});
        evolutions.push_back(std::move(list));
    }
    if (saveTables) {
        // The items' records: eight archives after the moves' in every game ("a/2/1/2").
        std::string items = layout->movesPath;
        const int at = (items[2] - '0') * 100 + (items[4] - '0') * 10 + items[6] - '0' + 8;
        items[2] = char('0' + at / 100), items[4] = char('0' + at / 10 % 10), items[6] = char('0' + at % 10);
        for (const auto& f : archive(fs, items.c_str())) itemPockets.push_back(f.size() < 36 ? -1 : u16(f, 8) >> 7 & 15);
        if (itemPockets.size() <= 700) return false;
        set_language(2);
        read_code(fs);
        return !speciesNames.empty();
    }
    const auto zones = archive(fs, layout->zonesPath);
    const size_t recordsFile = layout->zoneRecordsFile < 0 ? zones.size() - size_t(-layout->zoneRecordsFile) : size_t(layout->zoneRecordsFile);
    if (recordsFile < zones.size()) {
        const N3dsBytes all = n3ds_lz11(zones[recordsFile]);
        for (size_t o = 0; o + size_t(layout->zoneRecord) <= all.size(); o += size_t(layout->zoneRecord))
            zonePlaces.push_back(u16(all, o + 0x1C) & layout->zonePlaceMask);
    }
    read_wild(fs, zones);
    if (layout->family == N3dsFamily::SM) read_islands(fs, zones);
    else read_map(fs, zones);
    read_trainers(fs);
    set_language(2);
    read_code(fs); // needs how many items there are
    if (!machines.empty()) { // the bag's machine names
        speciesNames.clear();
        set_language(2);
    }
    return !speciesNames.empty();
}

// ---- wild Pokemon -----------------------------------------------------------------------------------------------------

static std::vector<N3dsWildTable> zone_tables(const N3dsBytes& zo, bool oras)
{
    static const std::vector<int> GRASS {20, 20, 10, 10, 10, 10, 5, 5, 4, 4, 1, 1}, WATER {50, 30, 15, 4, 1}, ROD {60, 35, 5}, HIDDEN {0, 0, 0};
    static const std::vector<std::pair<const char*, const std::vector<int>*>> XY_TABLES {
        {"GRASS / CAVE", &GRASS}, {"YELLOW FLOWERS", &GRASS}, {"PURPLE FLOWERS", &GRASS}, {"RED FLOWERS", &GRASS}, {"TALL GRASS", &GRASS},
        {"SURFING", &WATER}, {"ROCK SMASH", &WATER}, {"OLD ROD", &ROD}, {"GOOD ROD", &ROD}, {"SUPER ROD", &ROD}};
    static const std::vector<std::pair<const char*, const std::vector<int>*>> ORAS_TABLES {
        {"GRASS / CAVE", &GRASS}, {"TALL GRASS", &GRASS}, {nullptr, &HIDDEN}, {"SURFING", &WATER}, {"ROCK SMASH", &WATER},
        {"OLD ROD", &ROD}, {"GOOD ROD", &ROD}, {"SUPER ROD", &ROD}};
    if (zo.size() < 0x18 || !tag(zo, 0, "ZO") || u16(zo, 2) < 4) return {};
    const size_t start = u32(zo, 16), end = u32(zo, 20), header = oras ? 0x0E : 0x10;
    if (end > zo.size() || end < start + header + 4) return {};
    size_t at = start + header;
    const auto slot = [&](int percent, std::vector<N3dsWildSlot>& into) {
        if (at + 4 > end) return;
        const int raw = u16(zo, at), lo = zo[at + 2], hi = zo[at + 3];
        at += 4;
        if (raw & 0x7FF) into.push_back({raw & 0x7FF, raw >> 11, std::min(lo, hi), std::max(lo, hi), percent});
    };
    std::vector<N3dsWildTable> out;
    for (const auto& [method, rates] : oras ? ORAS_TABLES : XY_TABLES) {
        N3dsWildTable t {method, {}};
        for (int rate : *rates) slot(rate, t.slots);
        if (method && !t.slots.empty()) out.push_back(std::move(t));
    }
    N3dsWildTable hordes {"HORDES", {}};
    for (int h = 0; h < 3; ++h) {
        const size_t first = hordes.slots.size();
        for (int i = 0; i < 5; ++i) slot(ROD[size_t(h)], hordes.slots);
        // The rate is the horde's: a species in it carries it once (a species' slots are added up).
        for (size_t i = first + 1; i < hordes.slots.size(); ++i)
            for (size_t j = first; j < i; ++j) if (hordes.slots[j].species == hordes.slots[i].species) { hordes.slots[i].percent = 0; break; }
    }
    if (!hordes.slots.empty()) out.push_back(std::move(hordes));
    return out;
}

// Sun / Moon: which of an area's tables each of its zones has (Gen6Wild.smZoneTables).
static std::vector<std::set<int>> sun_moon_zone_tables(const std::vector<N3dsBytes>& sets, const std::vector<N3dsBytes>& events, int zones)
{
    std::set<int> all;
    for (int i = 0; i < int(sets.size()); ++i) all.insert(i);
    if (zones <= 1) return std::vector<std::set<int>>(size_t(std::max(0, zones)), all);
    const auto per_zone = [&](size_t list) { return list < events.size() ? n3ds_packed(events[list]) : std::vector<N3dsBytes> {}; };
    const auto count_at = [](const std::vector<N3dsBytes>& lists, int zone) { return size_t(zone) < lists.size() && lists[size_t(zone)].size() >= 4 ? int(u32(lists[size_t(zone)], 0)) : 0; };
    const auto patches = per_zone(6);
    std::vector<std::set<int>> named(static_cast<size_t>(zones));
    std::set<int> anywhere, fishing, rest;
    for (int zi = 0; zi < zones; ++zi)
        for (int r = 0, n = count_at(patches, zi); r < n; ++r) {
            const size_t o = size_t(4 + r * 28);
            if (o + 8 > patches[size_t(zi)].size()) break;
            const int t = int(u32(patches[size_t(zi)], o + 4));
            if (u32(patches[size_t(zi)], o) == 6 && all.count(t)) { named[size_t(zi)].insert(t); anywhere.insert(t); }
        }
    if (anywhere.empty()) return std::vector<std::set<int>>(size_t(zones), all);
    for (int i : all) {
        if (sets[size_t(i)].size() >= 4 && u32(sets[size_t(i)], 0) == 6) fishing.insert(i);
        else if (!anywhere.count(i)) rest.insert(i);
    }
    const auto a = per_zone(12), b = per_zone(13), c = per_zone(5);
    std::set<int> spots, points;
    for (int zi = 0; zi < zones; ++zi) {
        if (count_at(a, zi) > 0 || count_at(b, zi) > 0) spots.insert(zi);
        if (count_at(c, zi) > 0) points.insert(zi);
    }
    for (int zi = 0; zi < zones; ++zi) {
        if (spots.empty() || spots.count(zi)) for (int i : fishing) if (!anywhere.count(i)) named[size_t(zi)].insert(i);
        if (points.empty() || points.count(zi)) named[size_t(zi)].insert(rest.begin(), rest.end());
    }
    return named;
}

static std::vector<N3dsWildTable> sun_moon_area(const std::vector<N3dsBytes>& sets, const std::set<int>& only)
{
    constexpr size_t TABLE = 0x164;
    using Mets = std::vector<N3dsWildSlot>; // in the order first met
    std::vector<std::pair<const char*, Mets>> day;
    Mets night;
    const auto met = [](Mets& into, int species) -> N3dsWildSlot& {
        for (auto& m : into) if (m.species == species) return m;
        into.push_back({species, 0, 255, 0, 0});
        return into.back();
    };
    for (int i : only) {
        const N3dsBytes& e = sets[size_t(i)];
        if (e.size() < 4 + 2 * TABLE) continue;
        const uint32_t kind = u32(e, 0);
        const char* method = kind == 4 ? "SURFING" : kind == 6 ? "FISHING" : "GRASS / CAVE";
        for (size_t t = 0; t < 2; ++t) {
            const size_t o = 4 + t * TABLE;
            Mets* into = &night;
            if (t == 0) {
                auto found = std::find_if(day.begin(), day.end(), [&](const auto& d) { return !std::strcmp(d.first, method); });
                if (found == day.end()) { day.push_back({method, {}}); found = day.end() - 1; }
                into = &found->second;
            }
            std::map<int, std::pair<int, int>> chance; // species -> percent, form
            for (size_t k = 0; k < 10; ++k) {
                const uint32_t v = u32(e, o + 12 + k * 4);
                if (!(v & 0x7FF)) continue;
                auto [at, fresh] = chance.insert({int(v & 0x7FF), {0, int(v >> 11 & 31)}});
                (void) fresh;
                at->second.first += e[o + 2 + k];
            }
            const int lo = std::min(e[o], e[o + 1]), hi = std::max(e[o], e[o + 1]);
            for (const auto& [species, c] : chance) {
                N3dsWildSlot& m = met(*into, species);
                m.form = c.second;
                m.percent = std::max(m.percent, c.first);
                m.low = std::min(m.low, lo);
                m.high = std::max(m.high, hi);
            }
        }
    }
    std::vector<N3dsWildTable> out;
    std::set<int> by_day;
    for (auto& [method, mets] : day) {
        for (const auto& m : mets) by_day.insert(m.species);
        if (!mets.empty()) out.push_back({method, mets});
    }
    N3dsWildTable dark {"AT NIGHT", {}};
    for (const auto& m : night) if (!by_day.count(m.species)) dark.slots.push_back(m);
    if (!dark.slots.empty()) out.push_back(std::move(dark));
    return out;
}

void N3dsCart::read_wild(const N3dsRomFs& fs, const std::vector<N3dsBytes>& zones)
{
    if (layout->family != N3dsFamily::SM) {
        const bool oras = layout->family == N3dsFamily::ORAS;
        const size_t skip = oras ? 2 : 1;
        for (size_t i = 0; i + skip < zones.size(); ++i) wilds.push_back(zone_tables(n3ds_lz11(zones[i]), oras));
        return;
    }
    wilds.resize(zonePlaces.size());
    std::map<int, std::vector<int>> areas; // an area's zones, in the world's order
    for (const auto& f : archive(fs, "a/0/9/1")) {
        const auto parts = n3ds_packed(n3ds_lz11(f));
        if (parts.empty() || parts[0].size() < 16) continue;
        for (size_t k = u32(parts[0], 8), end = std::min<size_t>(u32(parts[0], 12), parts[0].size()); k + 4 <= end; k += 4)
            areas[u16(parts[0], k + 2)].push_back(u16(parts[0], k));
    }
    // Sun's archive or Moon's: the other path is an empty file.
    N3dsBytes f;
    const char* encounters = fs.garc_file("a/0/8/2", 9, f) ? "a/0/8/2" : fs.garc_file("a/0/8/3", 9, f) ? "a/0/8/3" : nullptr;
    if (!encounters) return;
    for (const auto& [area, list] : areas) {
        N3dsBytes tables, events;
        fs.garc_file(encounters, 11 * area + 9, tables);
        fs.garc_file(encounters, 11 * area, events);
        const auto sets = n3ds_packed(n3ds_lz11(tables));
        const auto picks = sun_moon_zone_tables(sets, n3ds_packed(n3ds_lz11(events)), int(list.size()));
        for (size_t i = 0; i < list.size(); ++i)
            if (size_t(list[i]) < wilds.size()) wilds[size_t(list[i])] = sun_moon_area(sets, picks[i]);
    }
}

// ---- the Town Map -----------------------------------------------------------------------------------------------------

static size_t index_of(const N3dsBytes& d, const char* pattern, size_t n, size_t from)
{
    const auto* bytes = reinterpret_cast<const uint8_t*>(pattern); // unsigned, as the file's: 0xFF isn't char's -1
    const auto at = std::search(d.begin() + long(std::min(from, d.size())), d.end(), bytes, bytes + n);
    return at == d.end() ? std::string::npos : size_t(at - d.begin());
}

void N3dsCart::read_map(const N3dsRomFs& fs, const std::vector<N3dsBytes>& zones)
{
    const MapSpec& spec = layout->family == N3dsFamily::ORAS ? HOENN : KALOS;
    const auto files = archive(fs, spec.archive);
    if (files.empty()) return;
    const N3dsBytes d = n3ds_lz11(files[0]);
    // The UI archive: a count, 0x40-byte names, then the files in that order; its pictures go by their footers.
    const uint32_t n = u32(d, 0);
    if (n < 1 || n > 1999 || 4 + size_t(n) * 0x40 > d.size()) return;
    std::vector<std::string> names;
    for (uint32_t i = 0; i < n; ++i) {
        const char* s = reinterpret_cast<const char*>(d.data()) + 4 + size_t(i) * 0x40;
        std::string name(s, strnlen(s, 0x40));
        if (name.size() > 6 && name.compare(name.size() - 6, 6, ".bclim") == 0) names.push_back(name);
    }
    size_t index = 0;
    for (size_t p = 0; (p = index_of(d, "CLIM\xFF\xFE\x14\x00", 8, p)) != std::string::npos; p += 8) {
        if (!tag(d, p + 0x14, "imag")) continue;
        const size_t length = u32(d, p + 0x24);
        if (!length || length > p) continue;
        const std::string name = index < names.size() ? names[index] : "";
        ++index;
        N3dsPicture* into = name == spec.image ? &mapPicture : name == "hero_obj.bclim" ? &pin : name == "heroine_obj.bclim" ? &girlPin : nullptr;
        if (into) *into = clim_picture({u16(d, p + 0x1C), u16(d, p + 0x1E), int(u32(d, p + 0x20)), slice(d, p - length, p)});
    }
    if (mapPicture.w != spec.width || mapPicture.h != spec.height) { mapPicture = {}; return; }
    // The layout's panes: a name (base 36), its place round the picture's middle and its size.
    std::map<std::string, N3dsSpot> panes;
    const size_t at = index_of(d, "CLYT\xFF\xFE", 6, 0);
    if (at != std::string::npos) {
        const size_t end = std::min(d.size(), at + u32(d, at + 0xC));
        size_t p = at + u16(d, at + 6);
        for (uint32_t i = 0, count = u32(d, at + 0x10); i < count && p + 8 <= end; ++i) {
            const size_t length = u32(d, p + 4);
            static const char* const PANES[] = {"pan1", "pic1", "bnd1", "txt1", "wnd1"};
            if (p + 0x4C <= end && std::any_of(std::begin(PANES), std::end(PANES), [&](const char* m) { return tag(d, p, m); })) {
                const char* s = reinterpret_cast<const char*>(d.data()) + p + 0xC;
                panes[std::string(s, strnlen(s, 16))] = {f32(d, p + 0x24), f32(d, p + 0x28), f32(d, p + 0x44), f32(d, p + 0x48)};
            }
            if (!length) break;
            p += length;
        }
    }
    const auto base36 = [](int v) {
        std::string s;
        do { s.insert(s.begin(), "0123456789abcdefghijklmnopqrstuvwxyz"[v % 36]); v /= 36; } while (v);
        return s;
    };
    const auto spotFiles = archive(fs, spec.spots);
    const N3dsBytes table = spotFiles.empty() ? N3dsBytes {} : n3ds_lz11(spotFiles[0]);
    std::map<int, N3dsSpot> byZone;
    for (size_t o = 0; o + size_t(spec.spotRecord) <= table.size(); o += size_t(spec.spotRecord)) {
        const auto pane = panes.find(base36(u16(table, o + 4)));
        if (pane == panes.end()) continue;
        const N3dsSpot& s = pane->second;
        byZone.insert({u16(table, o), {spec.width / 2.f + s.x, spec.height / 2.f - s.y, s.w, s.h}});
    }
    // Every zone through its outdoor zone (+0x1A).
    const size_t recordsFile = zones.size() - size_t(-layout->zoneRecordsFile);
    const N3dsBytes all = recordsFile < zones.size() ? n3ds_lz11(zones[recordsFile]) : N3dsBytes {};
    for (int z = 0; size_t((z + 1) * layout->zoneRecord) <= all.size(); ++z) {
        auto spot = byZone.find(u16(all, size_t(z * layout->zoneRecord + 0x1A)));
        if (spot == byZone.end()) spot = byZone.find(z);
        if (spot != byZone.end()) spots[z] = spot->second;
    }
}

void N3dsCart::read_islands(const N3dsRomFs& fs, const std::vector<N3dsBytes>& zones)
{
    if (zones.size() < 2) return;
    const N3dsBytes all = n3ds_lz11(zones[0]), worlds = n3ds_lz11(zones[1]);
    const size_t count = all.size() / size_t(layout->zoneRecord);
    std::vector<int> world;
    std::array<std::map<int, int>, 5> popular;
    for (size_t z = 0; z < count; ++z) {
        const size_t o = z * size_t(layout->zoneRecord);
        const int island = u16(all, o + 0x4E);
        zoneIsland.push_back(island >= 1 && island <= 4 ? island : 0);
        world.push_back(2 * z + 2 <= worlds.size() ? u16(worlds, 2 * z) : -1);
        if (zoneIsland.back()) ++popular[size_t(island)][world.back()];
        zoneArrival.push_back({-11.99f + float(int32_t(u32(all, o + 0x10))) * 0.0059f, -26.09f + float(int32_t(u32(all, o + 0x18))) * 0.0059f});
    }
    std::array<int, 5> main {-1, -1, -1, -1, -1};
    for (size_t i = 1; i < 5; ++i) {
        int best = 0;
        for (const auto& [w, n] : popular[i]) if (n > best) { best = n; main[i] = w; }
    }
    for (size_t z = 0; z < count; ++z) zoneOutdoor.push_back(zoneIsland[z] && world[z] == main[size_t(zoneIsland[z])]);
    const auto files = archive(fs, layout->townMapPath);
    if (files.empty()) return;
    const N3dsBytes d = n3ds_lz11(files[0]);
    const size_t k = index_of(d, "SARC", 4, 0);
    if (k == std::string::npos) return;
    const size_t dataOff = u32(d, k + 0xC), nodes = u16(d, k + 0x1A), names = k + 0x20 + nodes * 0x10 + 8;
    for (size_t i = 0; i < nodes; ++i) {
        const size_t at = k + 0x20 + i * 0x10;
        const uint32_t attr = u32(d, at + 4);
        const size_t no = names + (attr & 0xFFFF) * 4;
        if (!(attr & 0x01000000) || no >= d.size()) continue;
        const char* s = reinterpret_cast<const char*>(d.data()) + no;
        const std::string name(s, strnlen(s, d.size() - no));
        if (name.size() != 18 || name.compare(0, 11, "timg/land_0") || name[11] < '1' || name[11] > '4') continue;
        const N3dsBytes f = slice(d, k + dataOff + u32(d, at + 8), k + dataOff + u32(d, at + 12));
        if (f.size() < 0x28 || !tag(f, f.size() - 0x28, "FLIM")) continue;
        const size_t foot = f.size() - 0x28;
        const int w = u16(f, foot + 0x1C), h = u16(f, foot + 0x1E);
        N3dsPicture stored = clim_picture({w, h, f[foot + 0x22], slice(f, 0, foot)});
        if (stored.argb.empty()) continue;
        N3dsPicture& out = islands[size_t(name[11] - '1')];
        if (f[foot + 0x23] != 8) { out = std::move(stored); continue; }
        out = {h, w, std::vector<uint32_t>(stored.argb.size())};
        for (int y = 0; y < h; ++y) for (int x = 0; x < w; ++x) out.argb[size_t(x) * h + y] = stored.argb[size_t(y) * w + x];
    }
}

// ---- bosses, machines, pictures ---------------------------------------------------------------------------------------

void N3dsCart::read_trainers(const N3dsRomFs& fs)
{
    const TrainerSpec* spec = trainer_spec(layout);
    if (!spec) return;
    const auto data = archive(fs, spec->trainers), teams = archive(fs, spec->teams);
    if (data.empty() || data.size() != teams.size()) return;
    std::vector<int> ids(spec->gyms.begin(), spec->gyms.end());
    ids.insert(ids.end(), spec->league.begin(), spec->league.end());
    std::map<int, std::vector<N3dsBossMon>> read;
    for (int id : ids) {
        if (size_t(id) >= data.size()) return;
        const N3dsBytes &record = data[size_t(id)], &team = teams[size_t(id)];
        const int format = u8(record, 0), count = u8(record, size_t(spec->countAt));
        const size_t size = size_t(8 + (format & 2 ? 2 : 0) + (format & 1 ? 8 : 0));
        if (format > 3 || count < 1 || count > 6 || team.size() < size_t(count) * size) return;
        for (int i = 0; i < count; ++i) {
            const size_t o = size_t(i) * size, at = o + 8 + (format & 2 ? 2 : 0);
            N3dsBossMon m {u16(team, o + 4), u16(team, o + 6), u16(team, o + 2), format & 2 ? u16(team, o + 8) : 0, {}};
            if (m.species < 1 || m.species > 2000 || m.level < 1 || m.level > 100) return;
            if (format & 1) for (size_t k = 0; k < 4; ++k) if (u16(team, at + 2 * k)) m.moves.push_back(u16(team, at + 2 * k));
            read[id].push_back(std::move(m));
        }
    }
    trainers = std::move(read);
}

std::vector<N3dsBoss> N3dsCart::bosses_ahead(int badges) const
{
    const TrainerSpec* spec = layout ? trainer_spec(layout) : nullptr;
    if (!spec || trainers.empty()) return {};
    std::vector<int> ids(spec->league.begin(), spec->league.end());
    for (size_t i = 0; i < 8; ++i) if (!(badges >> i & 1)) { ids = {spec->gyms[i]}; break; }
    std::vector<N3dsBoss> out;
    for (int id : ids) out.push_back({id, line(trainerNames, id), trainers.at(id)});
    return out;
}

// The 3DS's backwards LZ: a packed .code unpacked from its end.
static N3dsBytes unpack_code(const N3dsBytes& in)
{
    if (in.size() < 8) return {};
    const uint32_t bounds = u32(in, in.size() - 8), grows = u32(in, in.size() - 4);
    if (grows > (64u << 20) || (bounds >> 24) > in.size() || (bounds & 0xFFFFFF) > in.size()) return {};
    N3dsBytes out(in.size() + grows);
    std::copy(in.begin(), in.end(), out.begin());
    size_t src = in.size() - (bounds >> 24), dst = out.size();
    const size_t top = in.size() - (bounds & 0xFFFFFF);
    while (src > top) {
        const int flags = in[--src];
        for (int bit = 0; bit < 8 && src > top; ++bit) {
            if (!(flags << bit & 0x80)) {
                if (!dst) return {};
                out[--dst] = in[--src];
                continue;
            }
            if (src < top + 2) return {};
            const int high = in[--src], low = in[--src];
            const size_t offset = size_t((high & 15) << 8 | low) + 3;
            for (int k = 0; k < (high >> 4) + 3; ++k) {
                if (!dst || dst - 1 + offset >= out.size()) return {};
                --dst;
                out[dst] = out[dst + offset];
            }
        }
    }
    return out;
}

void N3dsCart::read_code(const N3dsRomFs& fs)
{
    N3dsBytes code;
    if (!fs.exe(".code", code)) return;
    N3dsBytes pictures;
    if (itemPockets.empty() && fs.read(layout->itemIconPath, pictures)) garc_entries(pictures, [](int, uint32_t, uint32_t) { return false; }, &itemIconFiles);
    const size_t count = layout->family == N3dsFamily::XY ? 105 : layout->family == N3dsFamily::ORAS ? 107 : 100;
    const auto find = [&](const N3dsBytes& c) {
        // TM02 to TM06 are the same five moves in every family.
        for (size_t o = 0; o + 2 * count <= c.size(); o += 2) {
            if (u16(c, o + 2) != 337 || u16(c, o + 4) != 473 || u16(c, o + 6) != 347 || u16(c, o + 8) != 46 || u16(c, o + 10) != 92) continue;
            std::vector<int> raw;
            for (size_t i = 0; i < count; ++i) raw.push_back(u16(c, o + 2 * i));
            if (std::any_of(raw.begin(), raw.end(), [](int m) { return m < 1 || m > 1000; })) continue;
            // In the items' order (TM01-92, the first HMs, TM93-100, a later HM): put as the records' bits are.
            const size_t hms = layout->family == N3dsFamily::XY ? 5 : layout->family == N3dsFamily::ORAS ? 6 : 0;
            machines.assign(raw.begin(), raw.begin() + 92);
            machines.insert(machines.end(), raw.begin() + long(92 + hms), raw.begin() + long(100 + hms));
            machines.insert(machines.end(), raw.begin() + 92, raw.begin() + long(92 + hms));
            machines.insert(machines.end(), raw.begin() + long(100 + hms), raw.end());
            break;
        }
        // The Pokedex's forms: Unown's 28 come first and Deoxys' four after them, up to a zero.
        dexForms.clear();
        for (size_t o = 0; o + 10 <= c.size() && dexForms.empty(); o += 2)
            if (u16(c, o) == 201 && u16(c, o + 2) == 28 && !u16(c, o + 4) && u16(c, o + 6) == 386 && u16(c, o + 8) == 4)
                for (size_t at = o; at + 6 <= c.size() && u16(c, at); at += 6) dexForms.emplace_back(u16(c, at), u16(c, at + 2));
        const size_t items = itemNames.size();
        if (itemIconFiles <= 16 || items <= 16) return;
        for (size_t o = 0; o + 4 * items <= c.size(); o += 4) {
            bool ok = u32(c, o) < uint32_t(itemIconFiles);
            for (uint32_t i = 1; ok && i <= 16; ++i) ok = u32(c, o + 4 * i) == i - 1;
            if (!ok) continue;
            std::vector<int> list;
            for (size_t i = 0; i < items; ++i) list.push_back(int(u32(c, o + 4 * i)));
            if (std::any_of(list.begin(), list.end(), [&](int p) { return p < 0 || p >= itemIconFiles; })) continue;
            itemPictures = std::move(list);
            return;
        }
    };
    find(code);
    if (machines.empty()) find(unpack_code(code));
}

std::vector<std::vector<uint32_t>> N3dsCart::species_icons() const
{
    N3dsRomFs fs;
    if (!layout || !fs.open(path)) return {};
    const auto files = archive(fs, layout->iconPath);
    const IconTable t = icon_table(layout);
    const auto picture = [&](int index) {
        if (index < 0 || size_t(index) >= files.size()) return std::vector<uint32_t> {};
        const N3dsBytes d = n3ds_lz11(files[size_t(index)]);
        return icon32(layout->family == N3dsFamily::SM ? turned_picture(d, 40, 30, 12, 30) : palette_picture(d, 40, 30, 64, 32), true);
    };
    std::vector<std::vector<uint32_t>> out(size_t(egg_icon()) + 1);
    for (size_t i = 1; i < t.count && i < out.size(); ++i) out[i] = picture(t.plain[i]);
    for (size_t i = size_t(layout->maxSpecies) + 1; i < formOf.size() && i < out.size(); ++i) {
        const auto [species, form] = formOf[i];
        if (!species) continue;
        out[i] = out[size_t(species)];
        for (size_t k = 0; k < t.formCount; ++k) if (t.forms[k].key == (species << 8 | form)) { out[i] = picture(t.forms[k].icon); break; }
    }
    return out;
}

std::vector<std::vector<uint32_t>> N3dsCart::item_icons() const
{
    N3dsRomFs fs;
    if (itemPictures.empty() || !fs.open(path)) return {};
    const auto files = archive(fs, layout->itemIconPath);
    std::vector<std::vector<uint32_t>> pictures(files.size());
    for (size_t i = 0; i < files.size(); ++i) {
        const N3dsBytes d = n3ds_lz11(files[i]);
        if (layout->family == N3dsFamily::SM) pictures[i] = icon32(turned_picture(d, 32, 32, 0, 31), false);
        else if (d.size() >= 0x28 && tag(d, d.size() - 0x28, "CLIM")) {
            const int w = u16(d, d.size() - 0x28 + 0x1C), h = u16(d, d.size() - 0x28 + 0x1E);
            if (w >= 8 && w <= 128 && h >= 8 && h <= 128) pictures[i] = icon32(palette_picture(d, w, h, pow2(w), pow2(h)), false);
        }
    }
    std::vector<std::vector<uint32_t>> out(itemPictures.size());
    for (size_t i = 1; i < out.size(); ++i) if (size_t(itemPictures[i]) < pictures.size()) out[i] = pictures[size_t(itemPictures[i])];
    return out;
}

std::string N3dsCart::how(const N3dsEvolution& e) const
{
    const bool sm = layout->family == N3dsFamily::SM;
    static const std::set<int> LEVELS {4, 9, 10, 11, 12, 13, 14, 15, 23, 24, 28, 30, 31, 32, 33, 34};
    const int level = sm ? e.level : LEVELS.count(e.method) ? e.argument : 0;
    char buf[160], number[16];
    const auto with = [&](const char* key, const char* what) { return std::string(pd_trf(buf, sizeof buf, key, what, nullptr, nullptr, nullptr)); };
    std::snprintf(number, sizeof number, "%d", level);
    const std::string up = pd_tr("Level up"), lv = level > 0 ? with("LV {0}", number) : up;
    const auto join = [](std::initializer_list<std::string> parts) { std::string s; for (const auto& p : parts) s += (s.empty() ? "" : ", ") + p; return s; };
    switch (e.method) {
    case 1: return join({up, pd_tr("high friendship")});
    case 2: return join({up, pd_tr("high friendship"), pd_tr("by day")});
    case 3: return join({up, pd_tr("high friendship"), pd_tr("at night")});
    case 4: case 14: case 36: return lv;
    case 5: return pd_tr("Trade");
    case 6: return join({pd_tr("Trade"), with("holding {0}", item(e.argument))});
    case 7: return with("Trade for {0}", species(e.argument));
    case 8: case 42: return with("Use {0}", item(e.argument));
    case 9: return join({lv, pd_tr("ATTACK > DEFENSE")});
    case 10: return join({lv, pd_tr("ATTACK = DEFENSE")});
    case 11: return join({lv, pd_tr("ATTACK < DEFENSE")});
    case 12: case 13: return join({lv, pd_tr("by chance (personality)")});
    case 15: return join({lv, pd_tr("a free slot and a POKé BALL")});
    case 16: std::snprintf(number, sizeof number, "%d", e.argument); return join({up, with("BEAUTY {0}+", number)});
    case 17: return join({with("Use {0}", item(e.argument)), "♂"});
    case 18: return join({with("Use {0}", item(e.argument)), "♀"});
    case 19: return join({up, with("holding {0}", item(e.argument)), pd_tr("by day")});
    case 20: return join({up, with("holding {0}", item(e.argument)), pd_tr("at night")});
    case 21: return join({up, with("knows {0}", move(e.argument))});
    case 22: return join({up, with("{0} in the party", species(e.argument))});
    case 23: return join({lv, "♂"});
    case 24: case 34: return join({lv, "♀"});
    case 25: case 26: case 27: case 39: return join({up, pd_tr("at a special place")});
    case 28: return join({lv, pd_tr("Special condition")});
    case 29: return join({up, with("knows a {0} move", e.argument >= 0 && e.argument < 18 ? n3ds_type_names[e.argument] : "")});
    case 30: return join({lv, with("a {0} type in the party", "DARK")});
    case 31: return join({lv, pd_tr("in the rain")});
    case 32: case 37: return join({lv, pd_tr("by day")});
    case 33: case 38: return join({lv, pd_tr("at night")});
    case 40: return join({lv, pd_tr("at dusk")});
    default: return pd_tr("Special condition");
    }
}
