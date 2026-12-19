// Put at the end of a copy of mGBA's gb/renderers/software.c (pd_gb_core.cmake): the two loops a picture's time went
// into, a tile's eight pixels at a time. mGBA's own (mgbaDrawBackground) still draws a part of a tile. The same pixels.
#include <string.h>

// 3ds/test/gb_core's side that is all mGBA's.
#ifdef PD_GB_CORE_TEST
extern bool pd_test_stock;
#else
#define pd_test_stock false
#endif

// Four pixels' colours (0-3) from a nibble of the tile's upper byte over one of its lower byte, in memory order:
// the leftmost pixel is the nibble's top bit, or its bottom one for a tile flipped left to right.
static uint32_t pdFour[2][256][2];

__attribute__((constructor)) static void pdFourInit(void) {
    for (int i = 0; i < 256; ++i) {
        uint16_t px[4];
        for (int x = 0; x < 4; ++x) px[x] = (uint16_t) (((i >> (7 - x)) & 1) << 1 | ((i >> (3 - x)) & 1));
        memcpy(pdFour[0][i], px, 8);
        for (int x = 0; x < 4; ++x) px[x] = (uint16_t) (((i >> (4 + x)) & 1) << 1 | ((i >> x) & 1));
        memcpy(pdFour[1][i], px, 8);
    }
}

static void GBVideoSoftwareRendererDrawBackground(struct GBVideoSoftwareRenderer* renderer, uint8_t* maps, int startX, int endX, int sx, int sy, bool highlight) {
    if (pd_test_stock) {
        mgbaDrawBackground(renderer, maps, startX, endX, sx, sy, highlight);
        return;
    }
    if (startX < 0) startX = 0;
    if ((startX + sx) & 7) {
        int whole = startX + 8 - ((startX + sx) & 7);
        mgbaDrawBackground(renderer, maps, startX, whole, sx, sy, highlight);
        startX = whole;
    }
    if (startX >= endX) return;
    const bool low = GBRegisterLCDCIsTileData(renderer->lcdc), color = renderer->model >= GB_MODEL_CGB;
    const uint32_t priority = GBRegisterLCDCIsBgEnable(renderer->lcdc) ? OBJ_PRIORITY : 0;
    const uint32_t base = highlight ? PAL_HIGHLIGHT_BG : PAL_BG;
    const uint8_t* data = renderer->d.vram + (low ? 0 : 0x1000);
    const uint8_t* line = maps + ((sy >> 3) & 0x1F) * 0x20;
    const int y = sy & 7;
    uint16_t* row = &renderer->row[startX];
    uint16_t* end = &renderer->row[endX];
    unsigned at = (unsigned) (startX + sx) >> 3;
    for (; row < end; row += 8, ++at) {
        const uint8_t* cell = &line[at & 0x1F];
        const uint8_t* tile = data + (low ? *cell : (int8_t) *cell) * 16;
        uint32_t p = base;
        unsigned flip = 0;
        if (color) {
            GBObjAttributes attrs = cell[GB_SIZE_VRAM_BANK0];
            p |= GBObjAttributesGetCGBPalette(attrs) * 4;
            if (GBObjAttributesIsPriority(attrs)) p |= priority;
            if (GBObjAttributesIsBank(attrs)) tile += GB_SIZE_VRAM_BANK0;
            tile += (GBObjAttributesIsYFlip(attrs) ? 7 - y : y) * 2;
            flip = GBObjAttributesIsXFlip(attrs) ? 1 : 0;
        } else {
            tile += y * 2;
        }
        p |= p << 16;
        const unsigned lower = tile[0], upper = tile[1];
        const uint32_t* left = pdFour[flip][(upper & 0xF0) | lower >> 4];
        const uint32_t* right = pdFour[flip][(upper & 0xF) << 4 | (lower & 0xF)];
        if (flip) {
            const uint32_t* swap = left;
            left = right;
            right = swap;
        }
        uint32_t px[4] = { p | left[0], p | left[1], p | right[0], p | right[1] };
        memcpy(row, px, 16);
    }
}

// The line's pixels to the screen's colours, whole tiles from `x`; returns where it stopped. A Super Game Boy's palettes
// change by the tile: those stay mGBA's.
static int pdGbColors(const struct GBVideoSoftwareRenderer* renderer, color_t* restrict out, int x, int endX) {
    if (pd_test_stock) return x;
    if (renderer->model & GB_MODEL_SGB && !(renderer->model & GB_MODEL_CGB)) return x;
    const color_t* const palette = renderer->palette;
#if __BYTE_ORDER__ == __ORDER_LITTLE_ENDIAN__
    const uint8_t* low = (const uint8_t*) &renderer->row[x]; // a pixel's colour without its priority: the low byte
    if (renderer->model >= GB_MODEL_CGB) {                   // `lookup` is each colour itself there
        for (; x + 7 < (endX & ~7); x += 8, low += 16) {
            color_t a = palette[low[0]], b = palette[low[2]], c = palette[low[4]], d = palette[low[6]];
            out[x] = a;
            out[x + 1] = b;
            out[x + 2] = c;
            out[x + 3] = d;
            a = palette[low[8]], b = palette[low[10]], c = palette[low[12]], d = palette[low[14]];
            out[x + 4] = a;
            out[x + 5] = b;
            out[x + 6] = c;
            out[x + 7] = d;
        }
    }
#endif
    return x;
}
