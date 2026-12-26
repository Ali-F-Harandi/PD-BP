// melonDS presentation state, owned by the emulation thread.
#pragma once

#include "pk_nds.h"
#include "pk_nds_field.h"

namespace pk::nds {

// The host can rotate its output buffer as soon as a frame is published. Keep the core's source
// until the next draw so field reads and occasional CPU copies never depend on that buffer.
struct TopScreen {
    uint32_t pixels[PK_NDS_W * PK_NDS_H] {};
    bool usedOutput = false;

    bool bind(uint32_t* dst, size_t bytes);
    void beforeFrame(bool draw, const uint32_t* back);
    void drawSoftware(const uint32_t* src);
    /** Into [pixels] alone, for a game whose main picture changes screens (pk_nds_main_screen.h). */
    void drawOwn(const uint32_t* src);
    void sync();
    int screenBits(int bits, const uint32_t* bottom) const;

private:
    uint32_t* output = nullptr;              // caller-owned, write only
    const uint32_t* pending = nullptr;       // core-owned software framebuffer, before R/B conversion
};

inline bool needsBottom(bool visible, int bits, int fade, uint16_t power, uint32_t displayB)
{
    return visible || fade != 0
        || (bits & (PK_NDS_FIELD_MENU | PK_NDS_FIELD_TOUCH | PK_NDS_FIELD_DARK_TOP | PK_NDS_FIELD_DARK_BOTTOM)) != 0
        || (power & (1u << 15)) == 0 || (displayB & 0x30000u) == 0;
}

// Normally map the previous PBO. On first use or when waking a hidden screen, the current
// one is the only complete picture. Read both halves from it so they describe the same frame.
inline int readbackSlot(int current, bool previousFull, bool previousHasBottom, bool wantBottom)
{
    return previousFull && (!wantBottom || previousHasBottom) ? (current ^ 1) : current;
}

} // namespace pk::nds
