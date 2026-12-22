// The bytes a cart loads into the ITCM from [addr] on, read off the cart itself: for a host without the app's Kotlin
// (windows/ds-core) to hand to pk_nds_keep_itcm. Boundless Black 2's own code sits where our PC / FLY jobs go; left
// written over, its battle bag and party screens ran into them (PD-7RHTWQ: "ARM9: data abort (01FFC418)"). The same steps as
// the app's Gen5Lz.arm9 + BoundlessFinder.blocks: the ARM9 unpacked (backward LZ), then its autoload list's blocks.
#pragma once

#include <cstdint>
#include <cstring>
#include <vector>

// BoundlessBlack2.ITCM_KEEP_ADDR / _LEN: the window our jobs' hook, arguments and scripts sit in.
constexpr uint32_t PK_NDS_ITCM_KEEP_ADDR = 0x01FFC000, PK_NDS_ITCM_KEEP_LEN = 0x3000;

inline uint32_t pk_nds_image_u32(const std::vector<uint8_t>& d, size_t o)
{
    return (uint32_t) d[o] | (uint32_t) d[o + 1] << 8 | (uint32_t) d[o + 2] << 16 | (uint32_t) d[o + 3] << 24;
}

// Backward LZ (Gen5Lz.blz): the footer closes the [packedEnd] packed bytes of [raw]; what follows them stays as it is.
inline bool pk_nds_image_unpack(std::vector<uint8_t>& raw, size_t packedEnd)
{
    if (packedEnd < 8 || packedEnd > raw.size()) return false;
    const uint32_t lenHdr = pk_nds_image_u32(raw, packedEnd - 8), inc = pk_nds_image_u32(raw, packedEnd - 4);
    const size_t hdr = lenHdr >> 24, enc = lenHdr & 0xFFFFFF;
    if (inc > (8u << 20) || enc > packedEnd || hdr > enc) return false;
    std::vector<uint8_t> out(raw.begin(), raw.begin() + (ptrdiff_t) packedEnd);
    out.resize(packedEnd + inc);
    size_t src = packedEnd - hdr, dst = out.size();
    const size_t end = packedEnd - enc;
    while (src > end) {
        unsigned flags = raw[--src];
        for (int bit = 0; bit < 8 && src > end; bit++, flags <<= 1) {
            if (flags & 0x80) {
                if (src < end + 2) return false;
                src -= 2;
                const unsigned v = raw[src] | raw[src + 1] << 8;
                const size_t n = (v >> 12) + 3, disp = (v & 0xFFF) + 3;
                if (n > dst || dst - 1 + disp >= out.size()) return false;
                for (size_t i = 0; i < n; i++) {
                    dst--;
                    out[dst] = out[dst + disp];
                }
            } else {
                if (!dst) return false;
                out[--dst] = raw[--src];
            }
        }
    }
    out.insert(out.end(), raw.begin() + (ptrdiff_t) packedEnd, raw.end());
    raw.swap(out);
    return true;
}

// [rom]'s ARM9 as it is once loaded, unpacked, with where its module parameters sit in it ([params]); empty when the cart
// doesn't read as expected.
inline std::vector<uint8_t> pk_nds_arm9_image(const uint8_t* rom, size_t romLen, size_t* paramsAt = nullptr)
{
    if (!rom || romLen < 0x200) return {};
    const std::vector<uint8_t> header(rom, rom + 0x200);
    const uint32_t off = pk_nds_image_u32(header, 0x20), ram = pk_nds_image_u32(header, 0x28), size = pk_nds_image_u32(header, 0x2C);
    if (size < 0x1000 || size > (4u << 20) || off > romLen || size > romLen - off) return {};
    std::vector<uint8_t> d(rom + off, rom + off + size);
    // The module parameters sit 0x1C before the nitro code's magic; +0x14 is where the packed part ends in RAM (0: it isn't).
    size_t params = 0;
    for (size_t i = 0x1C; i + 8 <= d.size(); i += 4) {
        if (pk_nds_image_u32(d, i) == 0xDEC00621u && pk_nds_image_u32(d, i + 4) == 0x2106C0DEu) {
            params = i - 0x1C;
            break;
        }
    }
    if (!params) return {};
    const uint32_t packedEnd = pk_nds_image_u32(d, params + 0x14);
    if (packedEnd && (packedEnd < ram || !pk_nds_image_unpack(d, packedEnd - ram))) return {};
    if (params + 12 > d.size()) return {};
    if (paramsAt) *paramsAt = params;
    return d;
}

// [len] bytes from ITCM address [addr] as [rom] loads them; empty when the cart doesn't read as expected.
inline std::vector<uint8_t> pk_nds_itcm_image(const uint8_t* rom, size_t romLen, uint32_t addr, uint32_t len)
{
    size_t params = 0;
    const std::vector<uint8_t> d = pk_nds_arm9_image(rom, romLen, &params);
    if (d.empty()) return {};
    const uint32_t ram = (uint32_t) rom[0x28] | (uint32_t) rom[0x29] << 8 | (uint32_t) rom[0x2A] << 16 | (uint32_t) rom[0x2B] << 24;
    // The autoload list: its start, its end, where its blocks begin; 16-byte entries (address, size, two more).
    const uint64_t ramEnd = (uint64_t) ram + d.size();
    const uint32_t list = pk_nds_image_u32(d, params), listEnd = pk_nds_image_u32(d, params + 4), first = pk_nds_image_u32(d, params + 8);
    if (list <= ram || list >= listEnd || listEnd > ramEnd || first <= ram || first > list || (listEnd - list) % 16 || listEnd - list >= 0x400) return {};
    uint64_t at = first - ram;
    for (uint32_t e = list - ram; e < listEnd - ram; e += 16) {
        const uint32_t to = pk_nds_image_u32(d, e), n = pk_nds_image_u32(d, e + 4);
        if (to >= 0x01FF8000u && to <= addr && (uint64_t) to + n >= (uint64_t) addr + len) {
            const uint64_t from = at + (addr - to);
            if (from + len > d.size()) return {};
            return std::vector<uint8_t>(d.begin() + (ptrdiff_t) from, d.begin() + (ptrdiff_t) (from + len));
        }
        at += n;
    }
    return {};
}
