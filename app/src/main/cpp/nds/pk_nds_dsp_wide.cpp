// See pk_nds_dsp_wide.h. Mirrors shared/src/commonMain/cpp/nds/pk_nds_wide.cpp (software slices, 2D overlays/fog/weather,
// battle BG3 + scenery sprites + carried HP boxes, Gen 4 ground fill, edge-marking seam fix) against DSperate's Gpu3D,
// Renderer3D, Engine2D, and VramMap.

#include "dsperate_android.h"   // first: bionic's PAGE_SIZE macro would break DSperate's headers

#include "pk_nds_dsp_wide.h"

#include "core/nds.h"
#include "core/gpu/gpu.h"
#include "core/gpu/gpu3d.h"
#include "core/gpu/render3d.h"
#include "core/gpu/vram_map.h"

#include <algorithm>
#include <array>
#include <atomic>
#include <climits>
#include <condition_variable>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <exception>
#include <memory>
#include <mutex>
#include <thread>
#include <utility>
#include <vector>

using ds::u8;
using ds::u16;
using ds::u32;
using ds::u64;
using ds::s16;
using ds::s32;
using ds::s64;
using ds::NDS;
using ds::gpu::Engine2D;
using ds::gpu::Gpu3D;
using ds::gpu::LineRegs;
using ds::gpu::Polygon;
using ds::gpu::RenderState;
using ds::gpu::Renderer3D;
using ds::gpu::Vertex;
using ds::gpu::VramMap;
using ds::gpu::vram_fetch8;
using ds::gpu::vram_fetch16;

namespace {

constexpr int MAX_POLYS = 2048;
constexpr int MAX_VERTS = 8192;
constexpr int W3D = 256;
constexpr int H3D = 192;
constexpr int OVERLAP = 4;
constexpr int SPARE = 2;
constexpr int MX = PK_NDS_DSP_WIDE_MAX_MARGIN_X;
constexpr int MY = PK_NDS_DSP_WIDE_MAX_MARGIN_Y;
constexpr int OW = PK_NDS_DSP_WIDE_MAX_W;
constexpr int OH = PK_NDS_DSP_WIDE_MAX_H;
constexpr int EDGE_BAND = 5;
constexpr int EDGE_STEADY = 8;
constexpr int BOX_RUN = 3;
constexpr int BOX_CORNER[] = {2, 1};
constexpr u32 NONE = 0xFFFFFFFFu;
constexpr int HELPERS = 4;
constexpr u16 NO_FILL = 0xFFFF;

struct Image {
    std::vector<u32> px;
    int x0 = 0, x1 = 0, y0 = 0, y1 = 0;
    bool valid = false;
};

// Three banks per slice mirror DSperate's Gpu3D (writeBank -> readyBank on SWAP_BUFFERS, readyBank -> pendingBank at
// VBlank), so helper threads reading pendingBank never race with SWAP_BUFFERS firing early or late in the frame. The
// fourth is DS 60 FPS's in-between scene (pk_nds_dsp_wide_mid_*), pendingBank for the frame that shows it.
constexpr int MID_BANK = 3;
struct Slice {
    int sx = 0, sy = 0;
    bool active = false;
    std::vector<Vertex> verts[4];
    std::vector<Polygon> polys[4];
    std::array<const Polygon*, MAX_POLYS> sorted[4] {};
    u32 sortedCount[4] {};
    int writeBank = 0, readyBank = 1, pendingBank = 1;
    u32 numVerts = 0, numPolys = 0, numOpaque = 0;
    int heldBank = 0;                                       // the game's scene's, while the in-between one is collected
    u32 heldVerts = 0, heldPolys = 0, heldOpaque = 0;
    int x0 = 0, x1 = 0, y0 = 0, y1 = 0;
    Image image;
    int lastCount = 0;
};

struct Drawer {
    std::unique_ptr<Renderer3D> renderer;
    std::vector<const Polygon*> visible;
};

struct Pool {
    std::vector<std::thread> threads;
    std::mutex lock;
    std::condition_variable wake, done;
    u64 generation = 0;
    bool quit = false;
    int busy = 0;
    std::vector<Slice*> jobs;
    std::atomic<int> next {0};
    std::atomic<bool> failed {false};   // a slice found no memory: EXPAND goes off at the next frame
    bool pending = false;
};

struct Wide {
    NDS* nds = nullptr;
    bool on = false;
    Slice slices[15];   // (sy + 1) * 5 + sx + 2; 7 (screen itself) unused. sx in [-2, 2], sy in [-1, 1]
    Drawer drawers[HELPERS];
    Pool pool;
    std::vector<u32> out;   // OW x OH, the game frame's (0, 0) at (MX, MY)
    int cx0 = 0, cx1 = 0, cy0 = 0, cy1 = 0;
    std::vector<std::pair<u64, u8>> objHeld, objHeldNext;
    u32 edgeSeen[2][H3D] = {};
    u8 edgeSteady[2][H3D] = {};
    int undrawn = 0;
    bool noMid = false, midClosed = false;   // no memory for the in-between scene's lists; its polygons left out now
    int needL = 0, needR = 0, needT = 0, needB = 0;
    int askL = 0, askR = 0, askT = 0, askB = 0;
    u16 fill[2][H3D / 8] = {};
    u32 groundLit = 0xFFFFFFFFu;
    bool fillReady = false;
    RenderState pendingRstate {};   // latched at VBlank (line 192)
    RenderState rstateDraw {};      // snapshot handed to slice helpers (and used for edge-marking fix on compose)
    VramMap vramSnap {};            // snapshot handed to slice helpers (synced before any tex VRAM remap)
    u64 frameId = 0;
};

Wide wide;
bool fillNow = false;
bool groundFill = false;

// Engine A's 2D registers, palette and OAM at line 191 (before VBlank writes for the next frame are applied).
struct Shown2D {
    u32 DispCnt = 0;
    u16 BGCnt[4] = {}, BGXPos[4] = {}, BGYPos[4] = {};
    u8 WinCnt[4] = {};
    u8 Win0Coords[4] = {}, Win1Coords[4] = {};
    u16 BlendCnt = 0;
    u8 EVA = 0, EVB = 0, EVY = 0;
    u16 MasterBrightness = 0;
    u8 Screen = 0;   // 0 = top, 1 = bottom
    u16 Palette[512] = {};
    u16 OAM[512] = {};
    bool valid = false;
};
Shown2D shown2D;

void takeShown2D(Shown2D& d, const Engine2D& en)
{
    const LineRegs lr = en.regs().capture();
    d.DispCnt = lr.dispcnt;
    for (int i = 0; i < 4; i++) {
        d.BGCnt[i] = lr.bgcnt[i];
        d.BGXPos[i] = lr.bghofs[i];
        d.BGYPos[i] = lr.bgvofs[i];
        d.WinCnt[i] = lr.wincnt[i];
        d.Win0Coords[i] = lr.win0[i];
        d.Win1Coords[i] = lr.win1[i];
    }
    d.BlendCnt = lr.bldcnt;
    d.EVA = lr.eva;
    d.EVB = lr.evb;
    d.EVY = lr.evy;
    d.MasterBrightness = lr.master_bright;
    d.Screen = lr.screen;
    std::memcpy(d.Palette, en.regs().palette(), sizeof(d.Palette));
    std::memcpy(d.OAM, en.regs().oam(), sizeof(d.OAM));
    d.valid = true;
}

const Shown2D& shown(const NDS* nds)
{
    if (!shown2D.valid) takeShown2D(shown2D, nds->gpu.engine[0]);
    return shown2D;
}

void onLine191(const Engine2D& en, void*)
{
    takeShown2D(shown2D, en);
}

void waitSlices();
void applyNeed();

inline Slice& sliceAt(int sx, int sy) { return wide.slices[(sy + 1) * 5 + sx + 2]; }

// Unbound ground in the colour of the ground beside it (Gen 4 overworld: Route 8's gate, Veilstone, etc.).
void fillGround(Vertex* verts, Polygon* poly, int offX, int offY)
{
    s64 sx = 0, sy = 0;
    for (u32 i = 0; i < poly->nverts; i++) {
        sx += verts[poly->vtx[i]].sx;
        sy += verts[poly->vtx[i]].sy;
    }
    int x = (int) (sx / poly->nverts) + offX, y = (int) (sy / poly->nverts) + offY;
    const int side = x < W3D / 2 ? 0 : 1;
    const int band = std::clamp(y, 0, H3D - 1) / 8;
    u16 c = NO_FILL;
    for (int d = 0; d < H3D / 8 && c == NO_FILL; d++) {
        if (band - d >= 0 && wide.fill[side][band - d] != NO_FILL) c = wide.fill[side][band - d];
        else if (band + d < H3D / 8 && wide.fill[side][band + d] != NO_FILL) c = wide.fill[side][band + d];
    }
    if (c == NO_FILL) return;
    const u32 rgb[3] = {(u32) (c & 31), (u32) ((c >> 5) & 31), (u32) ((c >> 10) & 31)};
    for (u32 i = 0; i < poly->nverts; i++) {
        Vertex& v = verts[poly->vtx[i]];
        for (int k = 0; k < 3; k++) v.fcol[k] = rgb[k] ? (s32) ((rgb[k] << 4) | 0xF) : 0;
    }
    if (((poly->attr >> 4) & 3) == 2) poly->attr &= ~0x30u;
}

void takeFill(const u32* top)
{
    static std::vector<u32> count(1 << 15);
    std::fill(count.begin(), count.end(), 0);
    u16 best = NO_FILL;
    u32 most = 0;
    for (int i = 0; i < W3D * H3D; i++) {
        u32 p = top[i];
        u32 r = (p >> 19) & 31, gr = (p >> 11) & 31, b = (p >> 3) & 31;
        if (r + gr + b < 30 || b * 4 > (r + gr) * 3 + 16) continue;
        u16 c = (u16) (r | (gr << 5) | (b << 10));
        if (++count[c] > most) { most = count[c]; best = c; }
    }
    for (int side = 0; side < 2; side++)
        for (int band = 0; band < H3D / 8; band++) wide.fill[side][band] = best;
    wide.fillReady = best != NO_FILL;
}

inline bool unboundTexture(const Gpu3D& g)
{
    const u32 tp = g.texparam();
    return ((tp >> 26) & 7) == 0 && (tp & 0xFFFF) == 0 && ((tp & 0x000F0000) != 0 || (g.cur_polygon_attr() & 1) != 0);
}

inline bool unboundGround(const Gpu3D& g, const Vertex* const* in)
{
    const u32 lit = (u32) (in[0]->col[0] >> 12) | ((u32) (in[0]->col[1] >> 12) << 5) | ((u32) (in[0]->col[2] >> 12) << 10);
    if (g.texparam() & 0x000F0000) {
        wide.groundLit = lit;
        return true;
    }
    if (wide.groundLit == 0xFFFFFFFFu) return false;
    auto sum = [](u32 c) { return (c & 31) + ((c >> 5) & 31) + ((c >> 10) & 31); };
    return sum(lit) * 8 >= sum(wide.groundLit) * 7;
}

void addPolygon(Gpu3D& g, Slice& s, Vertex* cv, int nverts, bool facing)
{
    if (s.numPolys >= MAX_POLYS || s.numVerts + (u32) nverts > MAX_VERTS) return;
    const auto& vp = g.viewport();
    for (int i = 0; i < nverts; i++) {
        Vertex& vtx = cv[i];
        vtx.pos[3] &= 0x00FFFFFF;
        u32 px, py;
        const u32 w = (u32) vtx.pos[3];
        if (w == 0) {
            px = 0;
            py = 0;
        } else {
            px = (u32) vtx.pos[0] + w;
            py = (u32) (-vtx.pos[1]) + w;
            u32 den = w;
            if (w > 0xFFFF) {
                px >>= 1;
                py >>= 1;
                den >>= 1;
            }
            den <<= 1;
            px = ((px * vp[4]) / den) + vp[0];
            py = ((py * vp[5]) / den) + vp[3];
        }
        vtx.sx = (s32) (px & 0x1FF);
        vtx.sy = (s32) (py & 0xFF);
        vtx.fx = vtx.sx << 4;
        vtx.fy = vtx.sy << 4;
    }

    const u32 curAttr = g.cur_polygon_attr();
    // Zero-dot W check (matches Gpu3D::emit_polygon_clipped).
    if (!(curAttr & (1u << 13))) {
        bool zerodot = true, allbehind = true;
        for (int i = 0; i < nverts; i++) {
            if (cv[i].sx != cv[0].sx || cv[i].sy != cv[0].sy) { zerodot = false; break; }
            if ((u32) cv[i].pos[3] <= g.zero_dot_w_limit()) { allbehind = false; break; }
        }
        if (zerodot && allbehind) return;
    }

    Vertex* verts = s.verts[s.writeBank].data();
    Polygon* poly = &s.polys[s.writeBank][s.numPolys++];
    poly->nverts = (u32) nverts;
    poly->attr = curAttr;
    poly->texparam = g.texparam();
    poly->texpal = g.texpal();
    poly->degenerate = false;
    poly->facing = facing;
    const u32 texfmt = (poly->texparam >> 26) & 7;
    const u32 polyalpha = (curAttr >> 16) & 0x1F;
    poly->translucent = (texfmt == 1 || texfmt == 6) || (polyalpha > 0 && polyalpha < 31);
    poly->shadow_mask = (curAttr & 0x3F000030u) == 0x00000030u;
    poly->shadow = ((curAttr & 0x30u) == 0x30u) && !poly->shadow_mask;
    if (!poly->translucent) s.numOpaque++;

    for (int i = 0; i < nverts; i++) {
        u16 idx = (u16) s.numVerts++;
        Vertex& vt = verts[idx];
        vt = cv[i];
        for (int c = 0; c < 3; c++) {
            vt.fcol[c] = vt.col[c] >> 12;
            if (vt.fcol[c]) vt.fcol[c] = (vt.fcol[c] << 4) + 0xF;
        }
        poly->vtx[i] = idx;
    }
    if (fillNow) fillGround(verts, poly, s.sx * (W3D - OVERLAP), s.sy * (H3D - OVERLAP));

    // Bounds, W normalisation and Z (matches Gpu3D::finish_polygon).
    u32 vtop = 0, vbot = 0;
    s32 ytop = H3D, ybot = 0, xtop = W3D, xbot = 0;
    u32 wsize = 0;
    for (int i = 0; i < nverts; i++) {
        const Vertex& vt = verts[poly->vtx[i]];
        if (vt.sy < ytop) { xtop = vt.sx; ytop = vt.sy; vtop = (u32) i; }
        if (vt.sy > ybot || (vt.sy == ybot && vt.sx > xbot)) { xbot = vt.sx; ybot = vt.sy; vbot = (u32) i; }
        const u32 w = (u32) vt.pos[3];
        if (w == 0) poly->degenerate = true;
        if (w) {
            const u32 need = (35u - (u32) __builtin_clz(w)) & ~3u;
            if (need > wsize) wsize = need;
        }
    }
    poly->vtop = vtop;
    poly->vbot = vbot;
    poly->ytop = ytop;
    poly->ybot = ybot;
    poly->xtop = xtop;
    poly->xbot = xbot;
    if (ybot > H3D) poly->degenerate = true;
    poly->sort_key = ((u32) ybot << 8) | (u32) ytop;
    if (poly->translucent) poly->sort_key |= 0x10000u;
    const u32 flushAttr = g.flush_attr();
    poly->wbuffer = (flushAttr & 2u) != 0;

    for (int i = 0; i < nverts; i++) {
        const Vertex& vt = verts[poly->vtx[i]];
        s32 w, wshifted;
        if (wsize < 16) {
            w = vt.pos[3] << (16 - wsize);
            wshifted = w >> (16 - wsize);
        } else {
            w = vt.pos[3] >> (wsize - 16);
            wshifted = w << (wsize - 16);
        }
        s32 z;
        if (flushAttr & 2u) z = wshifted;
        else if (vt.pos[3]) z = (s32) ((((s64) vt.pos[2] * 0x4000) / vt.pos[3] + 0x3FFF) * 0x200);
        else z = 0x7FFE00;
        if (z < 0) z = 0;
        else if (z > 0xFFFFFF) z = 0xFFFFFF;
        poly->z[i] = z;
        poly->w[i] = w;
    }
    if (fillNow) {
        const u32 far = (g.clear_attr2() & 0x7FFFu) * 0x200u + 0x1FFu - 1u;
        for (int i = 0; i < nverts; i++) poly->z[i] = (s32) far;
        poly->attr &= ~(1u << 15);
    }
}

void onSubmit(Gpu3D& g, const Vertex* const* in, int nverts, bool facing, void*)
{
    if (wide.midClosed) return;
    fillNow = groundFill && unboundTexture(g) && unboundGround(g, in);
    if (fillNow && !wide.fillReady) return;
    const auto& vp = g.viewport();
    if (vp[0] != 0 || vp[4] != 256 || vp[3] != 0 || vp[5] != 192) return;
    s64 shiftX[4], shiftY[4];
    for (int i = 0; i < nverts; i++) {
        shiftX[i] = (s64) in[i]->pos[3] * (W3D - OVERLAP) / (W3D / 2);
        shiftY[i] = (s64) in[i]->pos[3] * (H3D - OVERLAP) / (H3D / 2);
    }
    for (Slice& s : wide.slices) {
        if (!s.active) continue;
        Vertex cv[10];
        bool fits = true;
        bool allL = true, allR = true, allT = true, allB = true;
        for (int i = 0; i < nverts; i++) {
            cv[i] = *in[i];
            const s64 w = cv[i].pos[3];
            const s64 x = (s64) cv[i].pos[0] - s.sx * shiftX[i];
            const s64 y = (s64) cv[i].pos[1] + s.sy * shiftY[i];
            if (x > INT32_MAX || x < INT32_MIN || y > INT32_MAX || y < INT32_MIN) fits = false;
            cv[i].pos[0] = (s32) x;
            cv[i].pos[1] = (s32) y;
            if (w <= 0) {
                allL = allR = allT = allB = false;
            } else {
                allL &= x < -w;
                allR &= x > w;
                allB &= y < -w;
                allT &= y > w;
            }
        }
        if (!fits || allL || allR || allT || allB) continue;
        const int n = g.clip_polygon_for_hook(cv, nverts);
        if (n > 0) addPolygon(g, s, cv, n, facing);
    }
}

bool onBoxTest(Gpu3D& g, Vertex* cube, void*)
{
    const auto& vp = g.viewport();
    if (vp[0] != 0 || vp[4] != 256 || vp[3] != 0 || vp[5] != 192) return false;
    s64 l = wide.needL, r = wide.needR, t = wide.needT, b = wide.needB;
    if (!(l | r | t | b)) return false;
    l += 4; r += 4; t += 4; b += 4;
    for (int i = 0; i < 8; i++) {
        const s64 x = cube[i].pos[0], y = cube[i].pos[1], w = cube[i].pos[3];
        cube[i].pos[0] = (s32) ((W3D * x - (r - l) * w) / (W3D + l + r));
        cube[i].pos[1] = (s32) ((H3D * y - (t - b) * w) / (H3D + t + b));
    }
    return true;
}

// The write bank's polygons in drawing order: translucent ones after the opaque ones, then Y-sorted, as Gpu3D's.
void sortBank(Slice& s, u32 flushAttr)
{
    const int wb = s.writeBank;
    auto& out = s.sorted[wb];
    u32 io = 0, it = s.numOpaque;
    for (u32 i = 0; i < s.numPolys; i++) {
        const Polygon* poly = &s.polys[wb][i];
        if (poly->translucent) out[it++] = poly;
        else out[io++] = poly;
    }
    std::stable_sort(out.begin(), out.begin() + ((flushAttr & 1u) ? s.numOpaque : s.numPolys),
        [](const Polygon* a, const Polygon* b) { return a->sort_key < b->sort_key; });
    s.sortedCount[wb] = s.numPolys;
}

void onSwap(Gpu3D& g, bool rendering, void*)
{
    for (Slice& s : wide.slices) {
        if (s.verts[0].empty()) continue;
        if (rendering) {
            sortBank(s, g.flush_attr());
            s.lastCount = (int) s.numPolys;
            s.readyBank = s.writeBank;
            for (int b = 0; b < MID_BANK; b++) {
                if (b != s.readyBank && b != s.pendingBank) { s.writeBank = b; break; }
            }
        }
        s.numVerts = s.numPolys = s.numOpaque = 0;
    }
}

void onVBlank(Gpu3D& g, void*)
{
    waitSlices();
    for (Slice& s : wide.slices) s.pendingBank = s.readyBank;
    wide.pendingRstate = g.render_state();
}

void onSync(void*)
{
    waitSlices();
}

inline u32 rgba(u32 r, u32 g, u32 b) { return 0xFF000000u | (b << 16) | (g << 8) | r; }

inline u32 shade(u32 r6, u32 g6, u32 b6, u32 mb)
{
    const u32 mode = mb >> 14, f = std::min<u32>(mb & 0x1F, 16);
    if (mode == 1) {
        r6 += ((63 - r6) * f) >> 4; g6 += ((63 - g6) * f) >> 4; b6 += ((63 - b6) * f) >> 4;
    } else if (mode == 2) {
        r6 -= (r6 * f + 0xF) >> 4; g6 -= (g6 * f + 0xF) >> 4; b6 -= (b6 * f + 0xF) >> 4;
    }
    return rgba((r6 << 2) | (r6 >> 4), (g6 << 2) | (g6 >> 4), (b6 << 2) | (b6 >> 4));
}

inline u32 shade(u32 c, u32 mb) { return shade(c & 0x3F, (c >> 8) & 0x3F, (c >> 16) & 0x3F, mb); }

inline u32 fx6(u32 c, u32 fx)
{
    const u32 mode = fx >> 14, f = std::min<u32>(fx & 0x1F, 16);
    u32 r = c & 0x3F, g = (c >> 8) & 0x3F, b = (c >> 16) & 0x3F;
    if (mode == 1) {
        r += ((63 - r) * f + 8) >> 4; g += ((63 - g) * f + 8) >> 4; b += ((63 - b) * f + 8) >> 4;
    } else if (mode == 2) {
        r -= (r * f + 7) >> 4; g -= (g * f + 7) >> 4; b -= (b * f + 7) >> 4;
    }
    return r | (g << 8) | (b << 16);
}

inline u32 toRgba(u32 argb) { return 0xFF000000u | ((argb & 0xFF) << 16) | (argb & 0xFF00) | ((argb >> 16) & 0xFF); }

inline bool nearColor(u32 a, u32 b)
{
    for (int sh = 0; sh < 24; sh += 8) {
        const int d = (int) ((a >> sh) & 0xFF) - (int) ((b >> sh) & 0xFF);
        if (d > 40 || d < -40) return false;
    }
    return true;
}

inline u32 widen(u16 c) { return ((c & 0x1F) << 1) | (((c >> 5) & 0x1F) << 9) | (((c >> 10) & 0x1F) << 17); }

inline u32 blend4(u32 a, u32 b, u32 eva, u32 evb)
{
    const u32 r = std::min<u32>(0x3F, ((a & 0x3F) * eva + (b & 0x3F) * evb + 8) >> 4);
    const u32 g = std::min<u32>(0x3F, (((a >> 8) & 0x3F) * eva + ((b >> 8) & 0x3F) * evb + 8) >> 4);
    const u32 bl = std::min<u32>(0x3F, (((a >> 16) & 0x3F) * eva + ((b >> 16) & 0x3F) * evb + 8) >> 4);
    return r | (g << 8) | (bl << 16);
}

inline u32 blend5(u32 a, u32 b)
{
    const u32 eva = ((a >> 24) & 0x1F) + 1, evb = 32 - eva;
    if (eva == 32) return a & 0x3F3F3F;
    const u32 r = std::min<u32>(0x3F, ((a & 0x3F) * eva + (b & 0x3F) * evb + 0x10) >> 5);
    const u32 g = std::min<u32>(0x3F, (((a >> 8) & 0x3F) * eva + ((b >> 8) & 0x3F) * evb + 0x10) >> 5);
    const u32 bl = std::min<u32>(0x3F, (((a >> 16) & 0x3F) * eva + ((b >> 16) & 0x3F) * evb + 0x10) >> 5);
    return r | (g << 8) | (bl << 16);
}

u32 bgIndex(const VramMap& vm, const Shown2D& u, int bg, int bx, int by, u16* entry = nullptr)
{
    const u16 cnt = u.BGCnt[bg & 3];
    const u32 disp = u.DispCnt;
    const int size = cnt >> 14;
    const int w = (size & 1) ? 512 : 256, h = (size & 2) ? 512 : 256;
    bx &= w - 1;
    by &= h - 1;
    const u32 mapBase = ((disp >> 27) & 7u) * 0x10000u + ((cnt >> 8) & 0x1Fu) * 0x800u;
    const u32 charBase = ((disp >> 24) & 7u) * 0x10000u + ((cnt >> 2) & 0xFu) * 0x4000u;
    int tx = bx >> 3, ty = by >> 3, block = 0;
    if (tx >= 32) { block += 1; tx -= 32; }
    if (ty >= 32) { block += w == 512 ? 2 : 1; ty -= 32; }
    const u16 e = vram_fetch16(vm, vm.abg, mapBase + (u32) block * 0x800u + (u32) (ty * 32 + tx) * 2u);
    if (entry) *entry = e;
    int px = bx & 7, py = by & 7;
    if (e & 0x400) px = 7 - px;
    if (e & 0x800) py = 7 - py;
    const u32 tile = e & 0x3FFu;
    if (cnt & 0x80) return vram_fetch8(vm, vm.abg, charBase + tile * 64u + (u32) (py * 8 + px));
    const u8 b = vram_fetch8(vm, vm.abg, charBase + tile * 32u + (u32) (py * 4 + px / 2));
    const u32 ci = (px & 1) ? (b >> 4) : (b & 0xFu);
    return ci ? ci + (u32) (e >> 12) * 16u : 0;
}

u16 bgPixel(const VramMap& vm, const Shown2D& u, int bg, int bx, int by)
{
    const u32 ci = bgIndex(vm, u, bg, bx, by);
    if (!ci) return 0;
    return (u16) (0x8000u | (u.Palette[ci] & 0x7FFFu));
}

struct Compose {
    const VramMap* vm = nullptr;
    const Shown2D* u = nullptr;
    u32 mb = 0;
    u32 backdrop = 0;
    u32 blendCnt = 0, eva = 0, evb = 0;
    u32 fx = 0;
    bool fx3D = false, fxBackdrop = false;
    struct Layer {
        int bg = 0, sx = 0, sy = 0, w = 256, h = 256;
        bool full = false;
        bool blend = true;
        u16 edge[2][H3D] = {};
        std::vector<u16> rows;
        std::vector<u8> rowDone;
    };
    Layer layers[3];
    int count = 0;
    // The field's weather when it's sprites (rain, Platinum's and HG / SS's): the screen's sprites over the 3D, pictured as
    // one sheet and tiled into the margins as the screen repeats (pk_nds_wide.cpp's Compose::weather).
    bool weather = false;
    u16 weatherSheet[W3D * H3D] = {};
    u8 bright[64] = {};
    u32 finish(u32 c) const { return 0xFF000000u | bright[c & 0x3F] | (bright[(c >> 8) & 0x3F] << 8) | (bright[(c >> 16) & 0x3F] << 16); }
};

Compose compose;
bool weatherField = false;   // this frame is the field's (no battle), so its sprites may be weather
bool wideInBattle = false;   // pk_nds_dsp_wide_in_battle: the field read's battle bit this frame

bool isOverlay(const Compose& k, int bg)
{
    for (int i = 0; i < k.count; i++) if (k.layers[i].bg == bg) return true;
    return false;
}

bool sheetLayer(const VramMap& vm, const Shown2D& u, int bg)
{
    const u16 cnt = u.BGCnt[bg];
    const u32 disp = u.DispCnt;
    const u32 mapBase = ((disp >> 27) & 7u) * 0x10000u + ((cnt >> 8) & 0x1Fu) * 0x800u;
    const u32 charBase = ((disp >> 24) & 7u) * 0x10000u + ((cnt >> 2) & 0xFu) * 0x4000u;
    const int size = cnt >> 14, blocks = ((size & 1) ? 2 : 1) * ((size & 2) ? 2 : 1);
    const u32 tileBytes = (cnt & 0x80) ? 64u : 32u;
    const int cells = blocks * 1024, allowed = cells / 8;
    int clear = 0;
    for (int i = 0; i < cells; i++) {
        const u16 e = vram_fetch16(vm, vm.abg, mapBase + (u32) i * 2u);
        const u32 addr = charBase + (e & 0x3FFu) * tileBytes;
        bool drawn = false;
        for (u32 b = 0; b < tileBytes && !drawn; b += 4) drawn = vm.read32(vm.abg, addr + b) != 0;
        if (!drawn && ++clear > allowed) return false;
    }
    return true;
}

u32 objPixel(const VramMap& vm, const Shown2D& u, u16 a0, u16 a1, u16 a2, int w, int h, int px, int py);
constexpr u32 OBJ_UNREAD = 0x10000;

// The field's weather sprites into k.weatherSheet (pk_nds_wide.cpp's setupWeather): the normal sprites drawn over the 3D,
// at least WEATHER_MIN of them, in three of the screen's four columns.
constexpr int WEATHER_MIN = 6;
// Black / White and their sequels: weather is at the 3D's own priority, the last; signs and lists are above it.
inline bool weatherSprite(int prio, int base) { return base == 3 ? prio == 3 : prio <= base; }
void setupWeather(Compose& k, const VramMap& vm, const Shown2D& u)
{
    static const int sizes[3][4][2] = {
        {{8, 8}, {16, 16}, {32, 32}, {64, 64}},
        {{16, 8}, {32, 8}, {32, 16}, {64, 32}},
        {{8, 16}, {8, 32}, {16, 32}, {32, 64}},
    };
    if (!(u.DispCnt & (1u << 12))) return;   // sprites off
    const int base = u.BGCnt[0] & 3;
    struct Sprite { u16 a0, a1, a2; int x, y, w, h; };
    Sprite list[128];
    int n = 0, columns = 0;
    for (int i = 0; i < 128; i++) {
        const u16 a0 = u.OAM[i * 4], a1 = u.OAM[i * 4 + 1], a2 = u.OAM[i * 4 + 2];
        if ((a0 & 0x300) == 0x200 || (a0 & 0x100)) continue;   // hidden, affine
        const int mode = (a0 >> 10) & 3, shape = a0 >> 14;
        if (mode >= 2 || shape == 3 || !weatherSprite((a2 >> 10) & 3, base)) continue;   // a window / bitmap sprite, or under the 3D
        const int w = sizes[shape][a1 >> 14][0], h = sizes[shape][a1 >> 14][1];
        int x = a1 & 0x1FF, y = a0 & 0xFF;
        if (x >= 256) x -= 512;
        if (y >= 192) y -= 256;
        if (x + w <= 0 || x >= W3D || y + h <= 0 || y >= H3D) continue;
        list[n++] = {a0, a1, a2, x, y, w, h};
        columns |= 1 << std::clamp((x + w / 2) * 4 / W3D, 0, 3);
    }
    if (n < WEATHER_MIN || __builtin_popcount((unsigned) columns) < 3) return;
    std::memset(k.weatherSheet, 0, sizeof k.weatherSheet);
    for (int i = 0; i < n; i++) {   // the lower OAM slot wins, as the 2D engine draws them
        const Sprite& o = list[i];
        for (int y = std::max(0, o.y); y < std::min(H3D, o.y + o.h); y++)
            for (int x = std::max(0, o.x); x < std::min(W3D, o.x + o.w); x++) {
                if (k.weatherSheet[y * W3D + x]) continue;
                const u32 c = objPixel(vm, u, o.a0, o.a1, o.a2, o.w, o.h, x - o.x, y - o.y);
                if (c && c != OBJ_UNREAD) k.weatherSheet[y * W3D + x] = (u16) c;
            }
    }
    k.weather = true;
}

void setupCompose(Compose& k, const VramMap& vm, const Shown2D& u, bool threeD)
{
    k.vm = &vm;
    k.u = &u;
    k.mb = u.MasterBrightness;
    if (!(u.DispCnt & 0x30000u)) k.mb = 0;
    for (u32 v = 0; v < 64; v++) k.bright[v] = (u8) (shade(v, k.mb) & 0xFF);
    k.backdrop = widen(u.Palette[0]);
    k.blendCnt = u.BlendCnt;
    k.eva = u.EVA;
    k.evb = u.EVB;
    k.count = 0;
    {
        const int fmode = (int) ((k.blendCnt >> 6) & 3);
        const bool windows = (u.DispCnt & 0xE000u) != 0;
        const bool outsideFx = !windows || (u.WinCnt[2] & 0x20u);
        k.fx = threeD && outsideFx && fmode >= 2 ? ((u32) (fmode - 1) << 14) | std::min<u32>(16, u.EVY) : 0;
        k.fx3D = (k.blendCnt & 1u) != 0;
        k.fxBackdrop = (k.blendCnt & 0x20u) != 0;
    }
    k.weather = false;
    if (!threeD) return;
    if (weatherField) setupWeather(k, vm, u);
    const bool alpha = ((k.blendCnt >> 6) & 3) == 1 && (k.blendCnt & 0x100u);
    const int mode = (int) (u.DispCnt & 7), basePrio = u.BGCnt[0] & 3;
    int order[3], n = 0;
    bool blended[4] = {};
    for (int bg = 1; bg <= 3; bg++) {
        const bool text = mode == 0 || (mode == 1 && bg < 3) || (mode == 2 && bg < 2);
        if (!text || !(u.DispCnt & (1u << (8 + bg)))) continue;
        if ((u.BGCnt[bg] & 3) >= basePrio) continue;
        blended[bg] = alpha && (k.blendCnt & (1u << bg));
        if (!blended[bg] && !sheetLayer(vm, u, bg)) continue;
        order[n++] = bg;
    }
    std::sort(order, order + n, [&](int a, int b) {
        return (u.BGCnt[a] & 3) != (u.BGCnt[b] & 3) ? (u.BGCnt[a] & 3) < (u.BGCnt[b] & 3) : a < b;
    });
    for (int i = 0; i < n; i++) {
        Compose::Layer& l = k.layers[k.count++];
        l.bg = order[i];
        l.blend = blended[l.bg];
        l.sx = u.BGXPos[l.bg];
        l.sy = u.BGYPos[l.bg];
        const int size = u.BGCnt[l.bg] >> 14;
        l.w = (size & 1) ? 512 : 256;
        l.h = (size & 2) ? 512 : 256;
        l.full = true;
        if (!l.blend) {
            l.rows.resize((size_t) l.w * l.h);
            l.rowDone.assign(l.h, 0);
            continue;
        }
        for (int y = 0; y < H3D; y++)
            for (int side = 0; side < 2; side++) {
                l.edge[side][y] = bgPixel(vm, u, l.bg, (side ? W3D - 1 : 0) + l.sx, y + l.sy);
                l.full &= l.edge[side][y] != 0;
            }
        for (int x = 0; x < W3D && l.full; x++)
            l.full = bgPixel(vm, u, l.bg, x + l.sx, l.sy) && bgPixel(vm, u, l.bg, x + l.sx, H3D - 1 + l.sy);
        if (l.full) {
            l.rows.resize((size_t) l.w * l.h);
            l.rowDone.assign(l.h, 0);
        }
    }
}

void decodeRow(const VramMap& vm, const Shown2D& u, const Compose::Layer& l, int by, u16* out)
{
    const u16 cnt = u.BGCnt[l.bg];
    const u32 disp = u.DispCnt;
    const u32 mapBase = ((disp >> 27) & 7u) * 0x10000u + ((cnt >> 8) & 0x1Fu) * 0x800u;
    const u32 charBase = ((disp >> 24) & 7u) * 0x10000u + ((cnt >> 2) & 0xFu) * 0x4000u;
    int ty = by >> 3, rowBlock = 0;
    if (ty >= 32) { rowBlock = l.w == 512 ? 2 : 1; ty -= 32; }
    for (int tx0 = 0; tx0 < l.w >> 3; tx0++) {
        int tx = tx0, block = rowBlock;
        if (tx >= 32) { block += 1; tx -= 32; }
        const u16 e = vram_fetch16(vm, vm.abg, mapBase + (u32) block * 0x800u + (u32) (ty * 32 + tx) * 2u);
        const int py = (e & 0x800) ? 7 - (by & 7) : (by & 7);
        const u32 tile = e & 0x3FFu;
        u16* dst = out + tx0 * 8;
        for (int i = 0; i < 8; i++) {
            const int px = (e & 0x400) ? 7 - i : i;
            u32 ci;
            if (cnt & 0x80) {
                ci = vram_fetch8(vm, vm.abg, charBase + tile * 64u + (u32) (py * 8 + px));
            } else {
                const u8 b = vram_fetch8(vm, vm.abg, charBase + tile * 32u + (u32) (py * 4 + px / 2));
                ci = (px & 1) ? (b >> 4) : (b & 0xFu);
                if (ci) ci += (u32) (e >> 12) * 16u;
            }
            dst[i] = ci ? (u16) (0x8000u | (u.Palette[ci] & 0x7FFFu)) : 0;
        }
    }
}

inline u16 overlayPixel(Compose& k, int x, int y, bool* blend = nullptr)
{
    const bool inX = x >= 0 && x < W3D, inY = y >= 0 && y < H3D;
    if (k.weather && !(inX && inY)) {
        const u16 c = k.weatherSheet[(((y % H3D) + H3D) % H3D) * W3D + ((x % W3D) + W3D) % W3D];
        if (c) {
            if (blend) *blend = false;
            return c;
        }
    }
    for (int i = 0; i < k.count; i++) {
        Compose::Layer& l = k.layers[i];
        u16 c = 0;
        if (inX && inY) {
            c = bgPixel(*k.vm, *k.u, l.bg, x + l.sx, y + l.sy);
        } else if (l.full) {
            const int by = (y + l.sy) & (l.h - 1);
            u16* row = &l.rows[(size_t) by * l.w];
            if (!l.rowDone[by]) {
                decodeRow(*k.vm, *k.u, l, by, row);
                l.rowDone[by] = 1;
            }
            c = row[(x + l.sx) & (l.w - 1)];
        } else if (inY) {
            c = l.edge[x < 0 ? 0 : 1][y];
        }
        if (c) {
            if (blend) *blend = l.blend;
            return c;
        }
    }
    return 0;
}

u32 objPixel(const VramMap& vm, const Shown2D& u, u16 a0, u16 a1, u16 a2, int w, int h, int px, int py)
{
    if (px < 0 || px >= w || py < 0 || py >= h) return 0;
    if ((a0 & 0x100) || ((a0 >> 10) & 3) == 3) return OBJ_UNREAD;
    const u32 disp = u.DispCnt;
    if (a1 & 0x2000) py = h - 1 - py;
    if (a1 & 0x1000) px = w - 1 - px;
    const bool c256 = (a0 & 0x2000) != 0;
    u32 tile = a2 & 0x3FFu;
    if (disp & 0x10u) tile = (tile << ((disp >> 20) & 3)) + (u32) ((py >> 3) * (w >> 3) << (c256 ? 1 : 0));
    else tile += (u32) (py >> 3) * 0x20u;
    u32 addr = tile << 5, ci;
    if (c256) {
        addr += (u32) ((py & 7) << 3) + (u32) ((px & ~7) << 3) + (u32) (px & 7);
        ci = vram_fetch8(vm, vm.aobj, addr & 0x3FFFFu);
    } else {
        addr += (u32) ((py & 7) << 2) + (u32) ((px & ~7) << 2) + (u32) ((px & 7) >> 1);
        const u8 b = vram_fetch8(vm, vm.aobj, addr & 0x3FFFFu);
        ci = (px & 1) ? (b >> 4) : (b & 0xFu);
    }
    if (!ci) return 0;
    const u32 pal = a2 >> 12;
    u16 c;
    if (c256 && (disp & 0x80000000u)) {
        c = vm.read16(vm.aobj_extpal, (pal * 256u + ci) * 2u);
    } else {
        c = u.Palette[0x100 + (c256 ? ci : pal * 16u + ci)];
    }
    return 0x8000u | (c & 0x7FFFu);
}

inline bool objOpaque(const VramMap& vm, const Shown2D& u, u16 a0, u16 a1, u16 a2, int w, int h, int px, int py)
{
    return objPixel(vm, u, a0, a1, a2, w, h, px, py) != 0;
}

bool bgThroughWindows(const VramMap& vm, const Shown2D& u, int bg, int x, int y)
{
    const u32 d = u.DispCnt;
    if (!(d & 0xE000u)) return true;
    auto inside = [&](const u8* c) {
        const bool inX = c[0] <= c[1] ? (x >= c[0] && x < c[1]) : (x >= c[0] || x < c[1]);
        const bool inY = c[2] <= c[3] ? (y >= c[2] && y < c[3]) : (y >= c[2] || y < c[3]);
        return inX && inY;
    };
    auto objWindow = [&]() {
        if (!(d & (1u << 12))) return false;
        static const int sizes[3][4][2] = {
            {{8, 8}, {16, 16}, {32, 32}, {64, 64}},
            {{16, 8}, {32, 8}, {32, 16}, {64, 32}},
            {{8, 16}, {8, 32}, {16, 32}, {32, 64}},
        };
        for (int i = 0; i < 128; i++) {
            const u16 a0 = u.OAM[i * 4], a1 = u.OAM[i * 4 + 1], a2 = u.OAM[i * 4 + 2];
            if (((a0 >> 10) & 3) != 2) continue;
            if (!(a0 & 0x100) && (a0 & 0x200)) continue;
            const int shape = (a0 >> 14) & 3;
            if (shape == 3) continue;
            int w = sizes[shape][(a1 >> 14) & 3][0], h = sizes[shape][(a1 >> 14) & 3][1];
            if ((a0 & 0x300) == 0x300) { w *= 2; h *= 2; }
            int ox = a1 & 0x1FF, oy = a0 & 0xFF;
            if (ox >= 256) ox -= 512;
            if (oy >= 192) oy -= 256;
            if (x < ox || x >= ox + w || y < oy || y >= oy + h) continue;
            if (objPixel(vm, u, a0, a1, a2, w, h, x - ox, y - oy)) return true;
        }
        return false;
    };
    u8 mask;
    if ((d & 0x2000u) && inside(u.Win0Coords)) mask = u.WinCnt[0];
    else if ((d & 0x4000u) && inside(u.Win1Coords)) mask = u.WinCnt[1];
    else if ((d & 0x8000u) && objWindow()) mask = u.WinCnt[3];
    else mask = u.WinCnt[2];
    return ((mask >> bg) & 1) != 0;
}

inline u32 composed(Compose& k, int x, int y, u32 c)
{
    const bool has3D = c != NONE && (c >> 24);
    const u32 under = has3D ? (c & 0x3F3F3Fu) : k.backdrop;
    u32 out = under;
    bool blend = true;
    const u16 o = k.count || k.weather ? overlayPixel(k, x, y, &blend) : 0;
    if (o) {
        const bool target2 = blend && (k.blendCnt & (has3D ? 0x100u : 0x2000u)) != 0;
        out = target2 ? blend4(widen(o), under, k.eva, k.evb) : widen(o);
    } else if (has3D && (k.blendCnt & 0x2000u)) {
        out = blend5(c, k.backdrop);
    }
    if (!o && k.fx && (has3D ? k.fx3D : k.fxBackdrop)) out = fx6(out, k.fx);
    return k.finish(out);
}

inline u32 at(const Image& im, int sx, int sy, int x, int y)
{
    if (!im.valid || x < im.x0 || x >= im.x1 || y < im.y0 || y >= im.y1) return NONE;
    return im.px[(size_t) (y - sy * (H3D - OVERLAP)) * W3D + (x - sx * (W3D - OVERLAP))];
}

inline u32 at(int sx, int sy, int x, int y) { return at(sliceAt(sx, sy).image, sx, sy, x, y); }

inline u32 marginPixel(int x, int y)
{
    const int sx = x < -(W3D - OVERLAP) ? -2 : x < 0 ? -1 : x >= W3D + (W3D - OVERLAP) ? 2 : x >= W3D ? 1 : 0;
    const int sy = y < 0 ? -1 : y >= H3D ? 1 : 0;
    if (sx == 0) {
        const int ax = x < SPARE ? -1 : x >= W3D - SPARE ? 1 : 0;
        if (ax) {
            const u32 c = at(ax, sy, x, y);
            if (c != NONE) return c;
        }
    } else if (sy == 0) {
        const int ay = y < SPARE ? -1 : y >= H3D - SPARE ? 1 : 0;
        if (ay) {
            const u32 c = at(sx, ay, x, y);
            if (c != NONE) return c;
        }
    }
    return at(sx, sy, x, y);
}

void sliceRect(int sx, int sy, int* x0, int* x1, int* y0, int* y1)
{
    const int ox = sx * (W3D - OVERLAP), oy = sy * (H3D - OVERLAP);
    *x0 = sx < 0 ? std::max(-(wide.needL + SPARE), ox) : sx == 0 ? 0 : std::max(W3D - OVERLAP, ox);
    *x1 = sx < 0 ? std::min(OVERLAP, ox + W3D) : sx == 0 ? W3D : std::min(W3D + wide.needR + SPARE, ox + W3D);
    *y0 = sy < 0 ? std::max(-(wide.needT + SPARE), oy) : sy == 0 ? 0 : std::max(H3D - OVERLAP, oy);
    *y1 = sy < 0 ? std::min(OVERLAP, oy + H3D) : sy == 0 ? H3D : std::min(H3D + wide.needB + SPARE, oy + H3D);
}

void drawSlice(Slice& s, Drawer& d)
{
    const int ox = s.sx * (W3D - OVERLAP), oy = s.sy * (H3D - OVERLAP);
    const s32 c0 = std::clamp(s.x0 - ox, 0, W3D);
    const s32 c1 = std::clamp(s.x1 - ox, 0, W3D);
    const s32 r0 = std::clamp(s.y0 - oy, 0, H3D);
    const s32 r1 = std::clamp(s.y1 - oy, 0, H3D);
    if (c0 >= c1 || r0 >= r1) {
        s.image.valid = false;
        return;
    }
    const int bank = s.pendingBank;
    const Vertex* verts = s.verts[bank].data();
    const u32 num = s.sortedCount[bank];
    d.visible.clear();
    for (u32 i = 0; i < num; i++) {
        const Polygon* p = s.sorted[bank][i];
        if (p->ybot < r0 || p->ytop >= r1) continue;
        s32 lo = 512, hi = -1;
        for (u32 v = 0; v < p->nverts; v++) {
            const s32 vx = verts[p->vtx[v]].sx;
            if (vx < lo) lo = vx;
            if (vx > hi) hi = vx;
        }
        if (hi >= c0 && lo < c1) d.visible.push_back(p);
    }
    d.renderer->render_slice(verts, d.visible.data(), (u32) d.visible.size(),
        wide.rstateDraw, wide.vramSnap, wide.frameId, c0, c1, r0, r1, s.image.px.data());
    s.image.x0 = c0 + ox;
    s.image.x1 = c1 + ox;
    s.image.y0 = r0 + oy;
    s.image.y1 = r1 + oy;
    s.image.valid = true;
}

void takeJobs(Drawer& d)
{
    Pool& p = wide.pool;
    // A texture new to the slices or a longer polygon list can find no memory, and an exception that leaves a thread ends
    // the app: the emulation thread hears of it instead (pk_nds_dsp_wide_frame).
    try {
        for (int i; (i = p.next.fetch_add(1)) < (int) p.jobs.size();) drawSlice(*p.jobs[i], d);
    } catch (const std::exception&) {
        p.failed = true;
    }
}

void helperLoop(int id)
{
    Pool& p = wide.pool;
    u64 seen = 0;
    for (;;) {
        {
            std::unique_lock<std::mutex> l(p.lock);
            p.wake.wait(l, [&] { return p.quit || p.generation != seen; });
            if (p.quit) return;
            seen = p.generation;
        }
        takeJobs(wide.drawers[id]);
        {
            std::lock_guard<std::mutex> l(p.lock);
            p.busy--;
        }
        p.done.notify_one();
    }
}

void drawSlices(NDS* nds)
{
    Pool& p = wide.pool;
    if (p.jobs.empty() || p.threads.empty()) return;
    wide.rstateDraw = wide.pendingRstate;
    wide.vramSnap = nds->bus.vram_map();
    wide.frameId = nds->frame_count;
    for (Slice* s : p.jobs) sliceRect(s->sx, s->sy, &s->x0, &s->x1, &s->y0, &s->y1);
    std::stable_sort(p.jobs.begin(), p.jobs.end(), [](Slice* a, Slice* b) {
        return (a->x1 - a->x0) * (a->y1 - a->y0) > (b->x1 - b->x0) * (b->y1 - b->y0);
    });
    p.next = 0;
    {
        std::lock_guard<std::mutex> l(p.lock);
        p.busy = (int) p.threads.size();
        p.generation++;
    }
    p.pending = true;
    p.wake.notify_all();
}

void waitSlices()
{
    Pool& p = wide.pool;
    if (!p.pending) return;
    std::unique_lock<std::mutex> l(p.lock);
    p.done.wait(l, [&] { return p.busy == 0; });
    p.pending = false;
}

void stopPool()
{
    waitSlices();
    Pool& p = wide.pool;
    {
        std::lock_guard<std::mutex> l(p.lock);
        p.quit = true;
    }
    p.wake.notify_all();
    for (std::thread& t : p.threads) t.join();
    p.threads.clear();
    p.quit = false;
    p.generation = 0;
    p.busy = 0;
    p.failed = false;
    p.jobs.clear();
}

void applyNeed()
{
    if (!wide.on) return;
    for (Slice& s : wide.slices) {
        const bool x = s.sx < 0 ? wide.needL > (-s.sx - 1) * (W3D - OVERLAP) :
                       s.sx > 0 ? wide.needR > (s.sx - 1) * (W3D - OVERLAP) : true;
        const bool y = s.sy < 0 ? wide.needT > 0 : s.sy > 0 ? wide.needB > 0 : true;
        s.active = (s.sx || s.sy) && x && y;
        if (s.active && s.verts[0].empty()) {
            for (int b = 0; b < 3; b++) {
                s.verts[b].resize(MAX_VERTS);
                s.polys[b].resize(MAX_POLYS);
            }
            s.image.px.assign(W3D * H3D, 0);
        }
    }
}

struct MirrorBg {
    bool on = false;
    int bgx = 0;
    u16 entries[32][64] = {};
    bool rowReady[256] = {};
    u64 rowSet[256][4] = {};
};
MirrorBg mirrorBg;

bool cellOnScreen(const MirrorBg& m, int cx)
{
    const int d = (cx * 8 - m.bgx) & 511;
    return d < W3D || d > 512 - 8;
}

bool strayCell(const MirrorBg& m, int cx, int ty)
{
    const u16 e = m.entries[ty][cx];
    return e && !(e & 0x400) && !cellOnScreen(m, cx);
}

void mirrorBgBegin(const VramMap& vm, const Shown2D& u, int bgx)
{
    MirrorBg& m = mirrorBg;
    m.on = false;
    if ((u.DispCnt & 7) != 0 || (u.BGCnt[3] >> 14) != 1) return;
    m.bgx = bgx & 511;
    for (int ty = 0; ty < 32; ty++)
        for (int cx = 0; cx < 64; cx++) bgIndex(vm, u, 3, cx * 8, ty * 8, &m.entries[ty][cx]);
    int cells = 0, flipped = 0;
    for (int ty = 0; ty < 32; ty++)
        for (int cx = 0; cx < 64; cx++) {
            const u16 e = m.entries[ty][cx];
            if (!e || cellOnScreen(m, cx)) continue;
            cells++;
            flipped += (e & 0x400) != 0;
        }
    if (!cells || flipped < cells * 7 / 8) return;
    m.on = true;
    std::memset(m.rowReady, 0, sizeof(m.rowReady));
}

u16 marginBgPixel(const VramMap& vm, const Shown2D& u, int bx, int by)
{
    MirrorBg& m = mirrorBg;
    bx &= 511;
    by &= 255;
    const int cx = bx >> 3, ty = by >> 3;
    if (!m.on || !strayCell(m, cx, ty)) return bgPixel(vm, u, 3, bx, by);
    const u32 ci = bgIndex(vm, u, 3, bx, by);
    if (!ci) return 0;
    if (!m.rowReady[by]) {
        std::memset(m.rowSet[by], 0, sizeof(m.rowSet[by]));
        for (int x = 0; x < W3D; x++) {
            const u32 c = bgIndex(vm, u, 3, m.bgx + x, by);
            m.rowSet[by][c >> 6] |= 1ull << (c & 63);
        }
        m.rowReady[by] = true;
    }
    if (m.rowSet[by][ci >> 6] & (1ull << (ci & 63))) return bgPixel(vm, u, 3, bx, by);
    int c0 = cx, c1 = cx;
    while (c0 > 0 && strayCell(m, c0 - 1, ty)) c0--;
    while (c1 < 63 && strayCell(m, c1 + 1, ty)) c1++;
    for (int rx : {c0 * 16 - 1 - bx, (c1 + 1) * 16 - 1 - bx}) {
        const int rc = rx >> 3;
        if (rx >= 0 && rx < 512 && !cellOnScreen(m, rc) && (m.entries[ty][rc] & 0x400)) return bgPixel(vm, u, 3, rx, by);
    }
    return bgPixel(vm, u, 3, bx, by);
}

void setWide(NDS* nds, bool on)
{
    if (nds == wide.nds && on == wide.on) return;
    waitSlices();
    if (wide.nds) {
        wide.nds->gpu3d.wide_submit_hook = nullptr;
        wide.nds->gpu3d.wide_swap_hook = nullptr;
        wide.nds->gpu3d.wide_vblank_hook = nullptr;
        wide.nds->gpu3d.wide_box_hook = nullptr;
        wide.nds->gpu3d.wide_sync_hook = nullptr;
        wide.nds->gpu3d.wide_hook_user = nullptr;
        wide.nds->gpu.wide_line191_hook = nullptr;
        wide.nds->gpu.wide_line191_user = nullptr;
    }
    shown2D.valid = false;
    wide.nds = nds;
    wide.on = nds && on;
    for (int i = 0; i < 15; i++) {
        wide.slices[i] = Slice();
        wide.slices[i].sx = i % 5 - 2;
        wide.slices[i].sy = i / 5 - 1;
    }
    wide.cx0 = wide.cx1 = wide.cy0 = wide.cy1 = 0;
    wide.objHeld.clear();
    wide.objHeldNext.clear();
    std::memset(wide.edgeSeen, 0, sizeof(wide.edgeSeen));
    std::memset(wide.edgeSteady, 0, sizeof(wide.edgeSteady));
    wide.undrawn = 0;
    wide.fillReady = false;
    wide.groundLit = 0xFFFFFFFFu;
    stopPool();
    if (!wide.on) {
        for (Drawer& d : wide.drawers) d = Drawer();
        wide.out.clear();
        wide.out.shrink_to_fit();
        return;
    }
    for (Drawer& d : wide.drawers) {
        d.renderer = std::make_unique<Renderer3D>(*nds);
        d.renderer->reset();
    }
    for (int i = 0; i < HELPERS; i++) wide.pool.threads.emplace_back(helperLoop, i);
    wide.out.assign((size_t) OW * OH, 0xFF000000u);
    wide.pendingRstate = nds->gpu3d.render_state();
    wide.rstateDraw = wide.pendingRstate;
    nds->gpu3d.wide_hook_user = &wide;
    nds->gpu3d.wide_submit_hook = onSubmit;
    nds->gpu3d.wide_swap_hook = onSwap;
    nds->gpu3d.wide_vblank_hook = onVBlank;
    nds->gpu3d.wide_box_hook = onBoxTest;
    nds->gpu3d.wide_sync_hook = onSync;
    nds->gpu.wide_line191_user = &wide;
    nds->gpu.wide_line191_hook = onLine191;
    applyNeed();
}

} // namespace

// No memory (or no thread) for the slices: EXPAND goes off and the game plays on. A 32-bit process holding a big cart has
// little left, and an exception past here ends the app.
void pk_nds_dsp_wide_set(NDS* nds, bool on)
{
    try {
        setWide(nds, on);
    } catch (const std::exception&) {
        setWide(nullptr, false);
    }
}

bool pk_nds_dsp_wide_on() { return wide.on; }

void pk_nds_dsp_wide_mid_begin()
{
    if (!wide.on) return;
    waitSlices();
    // No memory for the in-between scene's own lists: its margins are the game's scene's, and what the shadow submits
    // meanwhile is left out of them.
    try {
        for (Slice& s : wide.slices) {
            if (s.verts[0].empty()) continue;
            s.verts[MID_BANK].resize(s.verts[0].size());
            s.polys[MID_BANK].resize(s.polys[0].size());
        }
        wide.noMid = wide.midClosed = false;
    } catch (const std::exception&) {
        wide.noMid = wide.midClosed = true;
        return;
    }
    for (Slice& s : wide.slices) {
        if (s.verts[0].empty()) continue;
        s.heldBank = s.writeBank;
        s.heldVerts = s.numVerts;
        s.heldPolys = s.numPolys;
        s.heldOpaque = s.numOpaque;
        s.writeBank = MID_BANK;
        s.numVerts = s.numPolys = s.numOpaque = 0;
    }
}

void pk_nds_dsp_wide_mid_end(uint32_t flushAttr)
{
    wide.midClosed = false;
    if (!wide.on || wide.noMid) return;
    for (Slice& s : wide.slices) {
        if (s.verts[0].empty()) continue;
        sortBank(s, flushAttr);
        s.writeBank = s.heldBank;
        s.numVerts = s.heldVerts;
        s.numPolys = s.heldPolys;
        s.numOpaque = s.heldOpaque;
    }
}

void pk_nds_dsp_wide_mid_show(bool on)
{
    if (!wide.on || (on && wide.noMid)) return;
    waitSlices();
    for (Slice& s : wide.slices)
        if (!s.verts[MID_BANK].empty()) s.pendingBank = on ? MID_BANK : s.readyBank;
}

void pk_nds_dsp_wide_ground_fill(bool on) { groundFill = on; }

void pk_nds_dsp_wide_need(int left, int right, int top, int bottom)
{
    auto ahead = [](int ask, int& last) {
        const int step = std::max(0, ask - last);
        last = ask;
        return step ? ask + 2 * step + SPARE : ask;
    };
    wide.needL = std::clamp(ahead(left, wide.askL), 0, MX);
    wide.needR = std::clamp(ahead(right, wide.askR), 0, MX);
    wide.needT = std::clamp(ahead(top, wide.askT), 0, MY);
    wide.needB = std::clamp(ahead(bottom, wide.askB), 0, MY);
    try {
        applyNeed();
    } catch (const std::exception&) {
        setWide(nullptr, false);
    }
}

bool pk_nds_dsp_wide_frame(NDS* nds, const uint32_t* top, bool draw, bool margins, bool drawNext, bool battle)
{
    if (!wide.on || nds != wide.nds || !top) return false;
    waitSlices();
    if (wide.pool.failed) {
        setWide(nullptr, false);
        return false;
    }
    const int step = 1 + wide.undrawn;
    wide.undrawn = draw ? 0 : std::min(wide.undrawn + 1, 255);
    const Shown2D& unitA = shown(nds);
    const VramMap& vm = nds->bus.vram_map();
    const bool aOnTop = unitA.Screen == 0;
    const bool threeDOnTop = margins && aOnTop;

    if (!threeDOnTop) wide.fillReady = false;
    else if (draw) {
        const u16 mb = unitA.MasterBrightness;
        if (!((mb >> 14) & 3) || !(mb & 31)) takeFill(top);
    }

    const bool battleBg = battle && !threeDOnTop && aOnTop && (unitA.DispCnt & 7) <= 2 && (unitA.DispCnt & (1u << 11));
    const bool battle3D = battleBg && (unitA.DispCnt & (1u << 3)) && (unitA.DispCnt & (1u << 8)) &&
        (unitA.BGCnt[0] & 3) <= (unitA.BGCnt[3] & 3);
    const int bgx = unitA.BGXPos[3], bgy = unitA.BGYPos[3];
    int fade = 0;
    const u32 evy = std::min<u32>(16, unitA.EVY);
    {
        const u16 bc = unitA.BlendCnt;
        const int fmode = (bc >> 6) & 3;
        const bool windows = (unitA.DispCnt & 0xE000u) != 0;
        const bool outsideFx = !windows || (unitA.WinCnt[2] & 0x20u);
        if (battleBg && outsideFx && (bc & ((1u << 3) | (1u << 5))) && fmode >= 2) fade = fmode == 2 ? 1 : -1;
    }

    bool blackL[H3D] = {}, blackR[H3D] = {};
    weatherField = !battle && !wideInBattle;
    setupCompose(compose, vm, unitA, threeDOnTop);
    weatherField = false;
    if (aOnTop && (threeDOnTop || battleBg)) {
        const int mode = (int) (unitA.DispCnt & 7);
        const int base = battleBg ? 3 : 0;
        const int basePrio = unitA.BGCnt[base] & 3;
        // The field of Black / White and their sequels (the 3D at the last priority): what covers a row there is a panel - a
        // shop's boxes, a place's name sign - and ends with the screen; only black goes on (White 2's shop streaked across).
        const bool panels = basePrio == 3 && !battle && !wideInBattle;
        for (int bg = 1; bg <= 3; bg++) {
            if (bg == base || !(unitA.DispCnt & (1u << (8 + bg))) || (threeDOnTop && isOverlay(compose, bg))) continue;
            const bool text = mode == 0 || (mode == 1 && bg < 3) || (mode == 2 && bg < 2);
            const int prio = unitA.BGCnt[bg] & 3;
            if (!text || prio > basePrio || (prio == basePrio && bg > base)) continue;
            for (int y = 0; y < H3D; y++) {
                u16 cl = bgPixel(vm, unitA, bg, unitA.BGXPos[bg], y + unitA.BGYPos[bg]);
                u16 cr = bgPixel(vm, unitA, bg, W3D - 1 + unitA.BGXPos[bg], y + unitA.BGYPos[bg]);
                if (cl && !bgThroughWindows(vm, unitA, bg, 0, y)) cl = 0;
                if (cr && !bgThroughWindows(vm, unitA, bg, W3D - 1, y)) cr = 0;
                const bool across = cl && cr;
                for (int side = 0; side < 2; side++) {
                    const u16 c = side ? cr : cl;
                    if (c && (battleBg || (across && !panels) || !(c & 0x7FFFu))) (side ? blackR : blackL)[y] = true;
                }
            }
        }
    }

    bool edgeObjL[H3D] = {}, edgeObjR[H3D] = {};
    for (int side = 0; side < 2 && draw; side++) {
        u32 now[H3D];
        for (int y = 0; y < H3D; y++) now[y] = top[y * W3D + (side ? W3D - 1 : 0)];
        for (int y = 0; y < H3D; y++) {
            const u32* was = wide.edgeSeen[side];
            const bool held = now[y] == was[y] || (y > 0 && now[y] == was[y - 1]) || (y + 1 < H3D && now[y] == was[y + 1]);
            u8& n = wide.edgeSteady[side][y];
            n = held ? (u8) std::min(255, n + step) : 0;
        }
        std::memcpy(wide.edgeSeen[side], now, sizeof(now));
    }
    wide.objHeldNext.clear();

    struct Crossing { u16 a0, a1, a2; int x, y, w, h, prio; };
    Crossing crossing[128], offScreen[128];
    int numCrossing = 0, numOff = 0;
    if (draw && battleBg && (unitA.DispCnt & (1u << 12))) {
        static const int sizes[3][4][2] = {
            {{8, 8}, {16, 16}, {32, 32}, {64, 64}},
            {{16, 8}, {32, 8}, {32, 16}, {64, 32}},
            {{8, 16}, {8, 32}, {16, 32}, {32, 64}},
        };
        for (int i = 0; i < 128; i++) {
            const u16 a0 = unitA.OAM[i * 4], a1 = unitA.OAM[i * 4 + 1], a2 = unitA.OAM[i * 4 + 2];
            const u64 key = (u64) (a0 & 0xC300u) | ((u64) (a1 & 0xF1FFu) << 16) | ((u64) a2 << 32);
            u8 held = 0;
            for (auto& [k, n] : wide.objHeld) if (k == key) { held = (u8) std::min(255, n + step); break; }
            wide.objHeldNext.emplace_back(key, held);
            if (!(a0 & 0x100) && (a0 & 0x200)) continue;
            const int shape = (a0 >> 14) & 3;
            if (shape == 3) continue;
            int w = sizes[shape][(a1 >> 14) & 3][0], h = sizes[shape][(a1 >> 14) & 3][1];
            if ((a0 & 0x300) == 0x300) { w *= 2; h *= 2; }
            int x = a1 & 0x1FF, y = a0 & 0xFF;
            if (x >= 256) x -= 512;
            if (y >= 192) y -= 256;
            const int prio = (a2 >> 10) & 3;
            if (battle3D && prio > (unitA.BGCnt[0] & 3)) {
                const bool onScreen = x < W3D && x + w > 0 && y < H3D && y + h > 0;
                if (((a0 >> 10) & 3) < 2 && !(a0 & 0x100)) {
                    if (onScreen) crossing[numCrossing++] = {a0, a1, a2, x, y, w, h, prio};
                    else offScreen[numOff++] = {a0, a1, a2, x, y, w, h, prio};
                }
                continue;
            }
            if (held < EDGE_STEADY) continue;
            const bool left = x <= 0 && x + w > 0, right = x < W3D && x + w >= W3D;
            for (int r = std::max(0, y); r < std::min(H3D, y + h); r++) {
                edgeObjL[r] |= left && objOpaque(vm, unitA, a0, a1, a2, w, h, -x, r - y);
                edgeObjR[r] |= right && objOpaque(vm, unitA, a0, a1, a2, w, h, W3D - 1 - x, r - y);
            }
        }
    }
    for (bool more = numOff > 0; more;) {
        more = false;
        for (int i = 0; i < numOff; i++) {
            Crossing o = offScreen[i];
            for (int j = 0; j < numCrossing && !more; j++) {
                const Crossing& c = crossing[j];
                if (o.y != c.y || o.h != c.h || o.w != c.w || o.prio != c.prio || (o.a2 >> 12) != (c.a2 >> 12)) continue;
                for (int ox : {o.x, o.x + 512, o.x - 512}) {
                    if (ox + o.w != c.x && c.x + c.w != ox) continue;
                    o.x = ox;
                    crossing[numCrossing++] = o;
                    offScreen[i] = offScreen[--numOff];
                    more = true;
                    break;
                }
            }
            if (more) break;
        }
    }
    if (draw) wide.objHeld.swap(wide.objHeldNext);

    if (draw) {
        u32 mb = unitA.MasterBrightness;
        if (!(unitA.DispCnt & 0x30000u)) mb = 0;
        const u16 bd = unitA.Palette[0];
        const u32 backdrop = shade((bd & 0x1F) << 1, ((bd >> 5) & 0x1F) << 1, ((bd >> 10) & 0x1F) << 1, mb);
        const u32 off = (threeDOnTop || battleBg) ? backdrop : 0xFF000000u;
        auto bg6 = [&](u16 c) {
            u32 r = (c & 0x1F) << 1, g = ((c >> 5) & 0x1F) << 1, b = ((c >> 10) & 0x1F) << 1;
            if (fade) {
                auto f = [&](u32 v) { return fade > 0 ? v + (63 - v) * evy / 16 : v - v * evy / 16; };
                r = f(r); g = f(g); b = f(b);
            }
            return r | (g << 8) | (b << 16);
        };
        auto bgColor = [&](u16 c) { return shade(bg6(c), mb); };

        u32 carry[2][H3D] = {};
        if (battleBg) mirrorBgBegin(vm, unitA, bgx);
        if (battleBg) {
            for (int side = 0; side < 2; side++) {
                bool* objRows = side ? edgeObjR : edgeObjL;
                const int ex = side ? W3D - 1 : 0;
                bool covered[H3D] = {}, sure[H3D] = {};
                bool* bgRows = side ? blackR : blackL;
                for (int y = 0; y < H3D; y++) {
                    if (!objRows[y] || bgRows[y]) continue;
                    const u16 under = bgPixel(vm, unitA, 3, ex + bgx, y + bgy);
                    const u32 shownPx = toRgba(top[y * W3D + ex]);
                    const u32 bgc = under ? bgColor(under) : backdrop;
                    bool same = true;
                    for (int sh = 0; sh < 24; sh += 8)
                        same &= std::abs((int) ((shownPx >> sh) & 0xFF) - (int) ((bgc >> sh) & 0xFF)) <= 8;
                    if (same) continue;
                    covered[y] = true;
                    bool band = true;
                    for (int k = 1; k < EDGE_BAND && band; k++)
                        band = top[y * W3D + (side ? W3D - 1 - k : k)] == top[y * W3D + ex];
                    sure[y] = band && wide.edgeSteady[side][y] >= EDGE_STEADY;
                }
                for (int y = 0; y < H3D; y++) {
                    if (!covered[y]) continue;
                    int best = -1;
                    for (int d = 0; d < H3D && best < 0; d++) {
                        const int up = y - d, down = y + d;
                        bool upIn = up >= 0, downIn = down < H3D;
                        for (int k = y; upIn && k > up; k--) if (!covered[k - 1]) upIn = false;
                        for (int k = y; downIn && k < down; k++) if (!covered[k + 1]) downIn = false;
                        if (!upIn && !downIn) break;
                        if (upIn && sure[up]) best = up;
                        else if (downIn && sure[down]) best = down;
                    }
                    if (best >= 0) carry[side][y] = toRgba(top[best * W3D + ex]);
                }
            }
        }
        int runTop[2][H3D] = {}, runBottom[2][H3D] = {}, capW[2][H3D] = {};
        for (int side = 0; side < 2; side++)
            for (int y = 0; y < H3D;) {
                if (!carry[side][y]) { y++; continue; }
                int r1 = y;
                while (r1 + 1 < H3D && carry[side][r1 + 1]) r1++;
                int t = 1;
                while (y + t <= r1 && t < 3 && carry[side][y + t] == carry[side][y]) t++;
                for (int r = y; r <= r1; r++) { runTop[side][r] = y; runBottom[side][r] = r1; capW[side][r] = t; }
                y = r1 + 1;
            }

        wide.cx0 = -wide.needL;
        wide.cx1 = W3D + wide.needR;
        wide.cy0 = -wide.needT;
        wide.cy1 = H3D + wide.needB;
        for (int y = wide.cy0; y < wide.cy1; y++) {
            u32* row = &wide.out[(size_t) (y + MY) * OW + MX];
            if (y >= 0 && y < H3D) {
                const u32* src = top + y * W3D;
                for (int x = 0; x < W3D; x++) row[x] = toRgba(src[x]);
            }
            auto margin = [&](int x) {
                if (y >= 0 && y < H3D && (x < 0 ? blackL[y] : x >= W3D && blackR[y])) {
                    const int ex = x < 0 ? ((x % 2) + 2) % 2 : W3D - 2 + (x - (W3D - 2)) % 2;
                    row[x] = toRgba(top[y * W3D + ex]);
                    return;
                }
                if (battleBg) {
                    u32 obj = 0;
                    int objPrio = 4;
                    bool objSemi = false;
                    for (int i = 0; i < numCrossing && !obj; i++) {
                        const Crossing& o = crossing[i];
                        if (x < o.x || x >= o.x + o.w || y < o.y || y >= o.y + o.h) continue;
                        obj = objPixel(vm, unitA, o.a0, o.a1, o.a2, o.w, o.h, x - o.x, y - o.y) & 0xFFFFu;
                        objPrio = o.prio;
                        objSemi = ((o.a0 >> 10) & 3) == 1;
                    }
                    const int side = x < 0 ? 0 : 1;
                    if (y >= 0 && y < H3D && carry[side][y]) {
                        const int d = side ? x - (W3D - 1) : -x;
                        const int t = capW[side][y];
                        const int k = std::min(y - runTop[side][y], runBottom[side][y] - y);
                        const int end = BOX_RUN + t - (k < 2 ? BOX_CORNER[k] : 0);
                        if (d <= end - t) { row[x] = carry[side][y]; return; }
                        if (d <= end) { row[x] = carry[side][runTop[side][y]]; return; }
                    }
                    const u16 c = (y >= 0 && y < H3D) ? marginBgPixel(vm, unitA, x + bgx, y + bgy) : 0;
                    u32 under = bg6(c ? c : bd);
                    const bool objUnder = obj && objPrio <= (unitA.BGCnt[3] & 3);
                    if (objUnder) {
                        const u32 o6 = widen((u16) obj);
                        under = (objSemi && (unitA.BlendCnt & 0x800u)) ? blend4(o6, under, compose.eva, compose.evb) : o6;
                    }
                    if (battle3D) {
                        const u32 c3 = marginPixel(x, y);
                        if (c3 != NONE && (c3 >> 24)) {
                            const bool target2 = (unitA.BlendCnt & (objUnder ? 0x1000u : 0x800u)) != 0;
                            row[x] = shade(target2 ? blend5(c3, under) : (c3 & 0x3F3F3Fu), mb);
                            return;
                        }
                    }
                    row[x] = shade(under, mb);
                    return;
                }
                row[x] = threeDOnTop ? composed(compose, x, y, marginPixel(x, y)) : off;
            };
            for (int x = wide.cx0; x < 0; x++) margin(x);
            if (y < 0 || y >= H3D)
                for (int x = 0; x < W3D; x++) margin(x);
            for (int x = W3D; x < wide.cx1; x++) margin(x);
        }

        // Edge-marking seam cleanup along the screen's outer rows/columns and corners.
        if (threeDOnTop) {
            u32 edgeColors[8];
            for (int i = 0; i < 8; i++) {
                const u16 e = wide.rstateDraw.edge[i];
                const u32 r = (e << 1) & 0x3Eu, g = (e >> 4) & 0x3Eu, b = (e >> 9) & 0x3Eu;
                edgeColors[i] = 0x1F000000u | (r ? r + 1 : 0) | ((g ? g + 1 : 0) << 8) | ((b ? b + 1 : 0) << 16);
            }
            const bool edgeMarking = (wide.rstateDraw.dispcnt & (1u << 5)) != 0;
            auto fix = [&](int sx, int sy, int ex, int ey, int nx, int ny) {
                const u32 cn = at(sx, sy, nx, ny), ce = at(sx, sy, ex, ey);
                if (cn == NONE || ce == NONE || !(cn >> 24) || !(ce >> 24)) return;
                const u32 frame = toRgba(top[ey * W3D + ex]);
                bool outline = false;
                if (edgeMarking)
                    for (u32 c : edgeColors) outline |= composed(compose, ex, ey, c) == frame;
                if (!outline && !nearColor(composed(compose, nx, ny, cn), toRgba(top[ny * W3D + nx]))) return;
                wide.out[(size_t) (ey + MY) * OW + MX + ex] = composed(compose, ex, ey, ce);
            };
            for (int side = -1; side <= 1; side += 2) {
                const int ex = side < 0 ? 0 : W3D - 1, ey = side < 0 ? 0 : H3D - 1;
                if (sliceAt(side, 0).image.valid)
                    for (int y = 0; y < H3D; y++) fix(side, 0, ex, y, ex - side, y);
                if (sliceAt(0, side).image.valid)
                    for (int x = 0; x < W3D; x++) fix(0, side, x, ey, x, ey - side);
            }
            for (int sy = -1; sy <= 1; sy += 2)
                for (int sx = -1; sx <= 1; sx += 2) {
                    const int ex = sx < 0 ? 0 : W3D - 1, ey = sy < 0 ? 0 : H3D - 1;
                    fix(sx, sy, ex, ey, ex - sx, ey - sy);
                }
        }
    }

    wide.pool.jobs.clear();
    for (Slice& s : wide.slices) {
        if (s.verts[0].empty()) continue;
        s.image.valid = false;
        if (drawNext && s.active) wide.pool.jobs.push_back(&s);
    }
    drawSlices(nds);
    return draw;
}

void pk_nds_dsp_wide_view(uint32_t* out, int x0, int y0, int w, int h)
{
    for (int y = 0; y < h; y++) {
        const int sy = y0 + y;
        u32* dst = out + (size_t) y * w;
        if (!wide.on || sy < wide.cy0 || sy >= wide.cy1) {
            std::fill(dst, dst + w, 0xFF000000u);
            continue;
        }
        const u32* src = &wide.out[(size_t) (sy + MY) * OW + MX];
        for (int x = 0; x < w; x++) {
            const int sx = x0 + x;
            dst[x] = (sx >= wide.cx0 && sx < wide.cx1) ? src[sx] : 0xFF000000u;
        }
    }
}

void pk_nds_dsp_wide_rect(int* x, int* y, int* w, int* h)
{
    *x = wide.cx0;
    *y = wide.cy0;
    *w = wide.cx1 - wide.cx0;
    *h = wide.cy1 - wide.cy0;
}

void pk_nds_dsp_wide_in_battle(bool inBattle) { wideInBattle = inBattle; }

void pk_nds_dsp_wide_sync() { waitSlices(); }
