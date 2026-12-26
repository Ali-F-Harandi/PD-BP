// Rendering regressions, without a ROM or GPU. The host can recycle a direct buffer immediately
// after publication, and melonDS still flips its internal buffers on frames the host skips.
#include "pk_nds_frame.h"

#include <cstdio>
#include <cstdlib>

#define CHECK(expr) do { if (!(expr)) { \
    std::fprintf(stderr, "FAIL %s:%d: %s\n", __FILE__, __LINE__, #expr); \
    return EXIT_FAILURE; \
} } while (0)

int main()
{
    using namespace pk::nds;
    constexpr int count = PK_NDS_W * PK_NDS_H;
    static TopScreen top;
    static uint32_t a[count], b[count], bottom[count], output[count], next[count];
    a[0] = 0xFF112233;
    bottom[0] = 0xFFABCDEF;

    CHECK(!top.bind(output, sizeof(output) - 1));
    CHECK(top.bind(output, sizeof(output)));
    top.beforeFrame(true, a);
    top.drawSoftware(a);
    CHECK(top.usedOutput && output[0] == 0xFF332211 && top.pixels[0] == 0);
    CHECK(top.bind(next, sizeof(next)));
    output[0] = 0;  // the published buffer may now contain a wide image
    CHECK(top.screenBits(0, bottom) == 0);  // no false dark top or touch prompt

    top.beforeFrame(false, b);
    CHECK(!top.usedOutput && top.screenBits(0, bottom) == 0);
    top.sync();
    CHECK(top.pixels[0] == 0xFF332211);
    CHECK(top.screenBits(0, bottom) == 0);

    // Two skips: before a capture can overwrite A, preserve its last drawn pixels.
    a[0] = 0xFF445566;
    top.beforeFrame(true, a);
    top.drawSoftware(a);
    top.beforeFrame(false, b);
    top.beforeFrame(false, a);
    a[0] = 0;
    top.sync();
    CHECK(top.pixels[0] == 0xFF665544);
    CHECK(top.screenBits(0, bottom) == 0);

    // LCD swap: the disabled B is on top. A is still showing a touch-only page.
    CHECK(needsBottom(false, 0, 0, 0, 0x10000));
    CHECK(top.bind(nullptr, 0));
    top.beforeFrame(true, b);
    top.drawSoftware(b);
    CHECK(!top.usedOutput);
    CHECK(top.screenBits(0, bottom) == (PK_NDS_FIELD_DARK_TOP | PK_NDS_FIELD_TOUCH));
    bottom[0] = 0;
    CHECK(top.screenBits(0, bottom) == (PK_NDS_FIELD_DARK_TOP | PK_NDS_FIELD_DARK_BOTTOM));

    constexpr uint16_t normal = 1u << 15;
    CHECK(!needsBottom(false, PK_NDS_FIELD_SCREEN, 0, normal, 0x10000));
    CHECK(needsBottom(false, PK_NDS_FIELD_SCREEN, 16 << 8, normal, 0x10000));
    CHECK(needsBottom(false, PK_NDS_FIELD_SCREEN, 1, normal, 0x10000));
    CHECK(needsBottom(false, PK_NDS_FIELD_MENU, 0, normal, 0x10000));
    CHECK(needsBottom(false, PK_NDS_FIELD_TOUCH, 0, normal, 0x10000));
    CHECK(needsBottom(true, 0, 0, normal, 0x10000));

    // Both PBO rotations: cold start, hidden, wake, then pipelined readback again.
    for (int current = 0; current < 2; ++current) {
        CHECK(readbackSlot(current, false, true, true) == current);
        CHECK(readbackSlot(current, true, false, false) == (current ^ 1));
        CHECK(readbackSlot(current, true, false, true) == current);
        CHECK(readbackSlot(current, true, true, true) == (current ^ 1));
        CHECK(readbackSlot(current, true, true, false) == (current ^ 1));
    }
    return EXIT_SUCCESS;
}
