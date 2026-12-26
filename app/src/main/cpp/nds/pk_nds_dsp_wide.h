// EXPAND and ZOOM for DSperate (app/src/main/cpp/nds/pk_nds_dsp.cpp): pk_nds_wide.h's twin for DSperate's
// 3D and 2D engines.
//
// How: every polygon the game submits (ds::gpu::Gpu3D::wide_submit_hook) is also clipped again, shifted in clip space
// by about a screen, into 3-banked polygon lists of our own - one per slice round the screen (two rings horizontally,
// matching pk_nds_wide.cpp) - finalised at SWAP_BUFFERS (wide_swap_hook) and latched at VBlank (wide_vblank_hook).
// Helper threads with their own ds::gpu::Renderer3D instances draw the slices while the next frame runs (synced at
// VBlank and before any texture VRAM remap via wide_sync_hook), only the rows and columns the window shown needs, and
// the wide frame composes the game's untouched 256 x 192 top screen with the margins around it (3D overworld, 2D
// overlays/fog/weather, battle BG3 / scenery sprites / carried HP boxes, and edge-marking seam cleanup).
#pragma once

#include <cstdint>

namespace ds { struct NDS; }

/** Same max margins as pk_nds_wide.h (melonDS / BananaDS). */
constexpr int PK_NDS_DSP_WIDE_MAX_MARGIN_X = 504;
constexpr int PK_NDS_DSP_WIDE_MAX_MARGIN_Y = 96;
constexpr int PK_NDS_DSP_WIDE_MAX_W = 256 + 2 * PK_NDS_DSP_WIDE_MAX_MARGIN_X;
constexpr int PK_NDS_DSP_WIDE_MAX_H = 192 + 2 * PK_NDS_DSP_WIDE_MAX_MARGIN_Y;

/** Hooks [nds]'s 3D and 2D engines ([on] false or [nds] null: removes hooks and stops helpers). Between frames. */
void pk_nds_dsp_wide_set(ds::NDS* nds, bool on);

/** Whether it's on: false after a [pk_nds_dsp_wide_set] or [pk_nds_dsp_wide_need] with no memory for it. */
bool pk_nds_dsp_wide_on();

/** After each frame: composes the wide frame from the game's top screen ([topArgb]: DSperate's 0xAARRGGBB, 256 x 192)
 *  and the slices drawn after the last frame, then hands the slices for the next frame to the helpers. */
bool pk_nds_dsp_wide_frame(ds::NDS* nds, const uint32_t* topArgb, bool draw, bool margins = true, bool drawNext = true,
    bool battle = false);

/** How many pixels past each edge the window shown needs (left, right, above, below). Between frames. */
void pk_nds_dsp_wide_need(int left, int right, int top, int bottom);

/** Copies [x, x + w) x [y, y + h) in game-screen coordinates into [out] (w x h, RGBA 0xAABBGGRR). */
void pk_nds_dsp_wide_view(uint32_t* out, int x, int y, int w, int h);

/** What the last wide frame covers, in game-screen coordinates (for dsp_dump's wideshot). */
void pk_nds_dsp_wide_rect(int* x, int* y, int* w, int* h);

/** Before pk_nds_dsp_wide_frame: whether the field read says a battle runs (Black's all-3D battles reach it as the field's
 *  picture). The field's weather sprites are carried into the margins only outside one. */
void pk_nds_dsp_wide_in_battle(bool inBattle);

/** Waits for any slice helpers still running (before save/load state, reset, or deinit). */
void pk_nds_dsp_wide_sync();

/** DS 60 FPS (pk_nds_dsp_smooth.cpp): its in-between scene's margins, as pk_nds_wide.h's. At VBlank: between _begin and _end the
 *  polygons submitted (the shadow engine's) go into lists of their own; _show draws those instead of the game's scene's,
 *  until the next VBlank or _show(false). */
void pk_nds_dsp_wide_mid_begin();
void pk_nds_dsp_wide_mid_end(uint32_t flushAttr);
void pk_nds_dsp_wide_mid_show(bool on);

/** EXPAND's margins draw another area's untextured ground in the field's colour (HeartGold / SoulSilver, Platinum). */
void pk_nds_dsp_wide_ground_fill(bool on);
