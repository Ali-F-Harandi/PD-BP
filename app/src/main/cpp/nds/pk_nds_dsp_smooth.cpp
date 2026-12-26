// DS 60 FPS on DSperate: pk_nds_smooth.cpp's way (what it does and where it's from is there and in docs/plans/ds-60fps.md),
// with the scenes read and replayed by the same code (pk_nds_smooth_scene.h). What's DSperate's own:
//
// It runs SWAP_BUFFERS as it comes, so the next scene's commands can run before the VBlank that shows this one: a scene
// is closed at its swap (OnSwap), and only read and replayed at the VBlank. The in-between scene is drawn by handing
// the renderer the shadow Gpu3D instead of the game's for one frame (OnRender), so the game's lists never hold anything of
// ours. The renderer's finished picture does for that frame, and both a display capture (game memory) and a savestate would
// take it: a capture armed between line 215 and line 0 has the game's scene drawn over it first (OnLatch), and a savestate
// is written with the game's scene in its place (pk_nds_dsp_smooth_saving).

#include "dsperate_android.h"   // first: bionic's PAGE_SIZE macro would break DSperate's headers

#include "pk_nds_dsp_smooth.h"
#include "pk_nds_dsp_wide.h"
#include "pk_nds_smooth_scene.h"

#include <algorithm>
#include <array>
#include <cstring>
#include <memory>
#include <mutex>
#include <new>

#include "core/gpu/gpu3d.h"
#include "core/nds.h"

namespace ds::gpu {

// Gpu3D's friend (dsperate.cmake)
struct PkSmooth3D {
    // what a replay needs from the engine at the start of a scene
    struct Geometry {
        u32 matrixMode;
        std::array<s32, 16> proj, pos, vec, tex, projStack, texStack;
        std::array<std::array<s32, 16>, 32> posStack, vecStack;
        s32 projSp, posSp, texSp;
        std::array<u32, 6> viewport;
        u32 polyMode;
        s16 curVertex[3];
        u8 vertexColor[3];
        s16 texcoords[2], rawTexcoords[2], normal[3];
        s16 lightDir[4][3];
        s32 specRecip[4];
        u8 lightColor[4][3];
        u8 matDiffuse[3], matAmbient[3], matSpecular[3], matEmission[3];
        bool useShininess;
        std::array<u8, 128> shininess;
        u32 polygonAttr, curPolygonAttr, texparam, texpal;
        Vertex tempVtx[4];
        u32 vertexNum, vertexInPoly, consecutivePolys;
        // the polygons of a scene are built with the last swap's attributes, not its own
        u32 flushAttr;
        u32 zeroDotWLimit;
    };

    // copies either way: [geo] from the engine, or the engine from it
    template <class G, class E, class Copy>
    static void each(G& geo, E& g, Copy&& copy)
    {
        copy(geo.matrixMode, g.matrix_mode_);
        copy(geo.proj, g.proj_); copy(geo.pos, g.pos_); copy(geo.vec, g.vec_); copy(geo.tex, g.tex_);
        copy(geo.projStack, g.proj_stack_); copy(geo.texStack, g.tex_stack_);
        copy(geo.posStack, g.pos_stack_); copy(geo.vecStack, g.vec_stack_);
        copy(geo.projSp, g.proj_sp_); copy(geo.posSp, g.pos_sp_); copy(geo.texSp, g.tex_sp_);
        copy(geo.viewport, g.viewport_);
        copy(geo.polyMode, g.poly_mode_);
        copy(geo.curVertex, g.cur_vertex_); copy(geo.vertexColor, g.vertex_color_);
        copy(geo.texcoords, g.texcoords_); copy(geo.rawTexcoords, g.raw_texcoords_); copy(geo.normal, g.normal_);
        copy(geo.lightDir, g.light_dir_); copy(geo.specRecip, g.spec_recip_); copy(geo.lightColor, g.light_color_);
        copy(geo.matDiffuse, g.mat_diffuse_); copy(geo.matAmbient, g.mat_ambient_);
        copy(geo.matSpecular, g.mat_specular_); copy(geo.matEmission, g.mat_emission_);
        copy(geo.useShininess, g.use_shininess_); copy(geo.shininess, g.shininess_);
        copy(geo.polygonAttr, g.polygon_attr_); copy(geo.curPolygonAttr, g.cur_polygon_attr_);
        copy(geo.texparam, g.texparam_); copy(geo.texpal, g.texpal_);
        copy(geo.tempVtx, g.temp_vtx_);
        copy(geo.vertexNum, g.vertex_num_); copy(geo.vertexInPoly, g.vertex_in_poly_);
        copy(geo.consecutivePolys, g.consecutive_polys_);
        copy(geo.flushAttr, g.flush_attr_); copy(geo.zeroDotWLimit, g.zero_dot_w_limit_);
    }
    template <class T> static void put(T& to, const T& from) { std::memcpy(&to, &from, sizeof(T)); }

    static void take(Geometry& geo, Gpu3D& g)
    {
        g.normalise_temp_vtx();   // the vertices in progress in their own order, as a savestate takes them
        each(geo, g, [](auto& a, auto& b) { put(a, b); });
    }

    // the shadow at the scene's start, with no polygons
    static void restore(Gpu3D& shadow, Geometry& geo, const Gpu3D& main)
    {
        each(geo, shadow, [](auto& a, auto& b) { put(b, a); });
        shadow.reset_vptr();
        shadow.clip_dirty_ = true;
        shadow.last_strip_poly_ = nullptr;
        shadow.dispcnt_ = 0;
        shadow.geometry_on_ = shadow.rendering_on_ = true;
        shadow.num_vertices_ = shadow.num_polygons_ = shadow.num_opaque_ = 0;
        shadow.pk_zoom = main.pk_zoom;   // BATTLE ZOOM's view, as the real scenes are drawn with it
    }

    static void run(Gpu3D& shadow, u8 command, const u32* params) { shadow.exec_single(command, params); }
    static void vertex(Gpu3D& shadow, s16 x, s16 y, s16 z)
    {
        shadow.cur_vertex_[0] = x;
        shadow.cur_vertex_[1] = y;
        shadow.cur_vertex_[2] = z;
    }
    static const s32* clip(Gpu3D& shadow)
    {
        shadow.update_clip_matrix();
        return shadow.clip_.data();
    }
    static const s32* position(const Gpu3D& shadow) { return shadow.pos_.data(); }

    // the shadow's scene whole and not empty (bit 13: the polygon / vertex RAM overflow)
    static bool complete(const Gpu3D& shadow) { return shadow.num_polygons_ > 0 && !(shadow.dispcnt_ & (1u << 13)); }

    // its list finished as the game's own is, in a bank no raster reads
    static void finish(Gpu3D& shadow, u32 flushAttr)
    {
        shadow.rendered_before_ = false;   // no comparing it with the last one
        shadow.exec_single(0x50, &flushAttr);
        shadow.pending_bank_ = shadow.render_bank_;
    }
    static void aboutToRender(Gpu3D& shadow, const Gpu3D& main)
    {
        shadow.raster_bank_ = shadow.pending_bank_;
        shadow.rstate_ = main.rstate_;
        shadow.render_identical_ = false;
    }

    // the game's own scene over the in-between one in the renderer's picture
    static void drawReal(Gpu3D& g)
    {
        g.renderer_.sync_all();
        {
            std::lock_guard<std::mutex> lk(g.bank_mu_);
            g.raster_bank_ = g.pending_bank_;
        }
        const bool identical = g.render_identical_;
        g.render_identical_ = false;   // to the last one drawn, which isn't the game's
        g.renderer_.pk_redraw(g);
        g.render_identical_ = identical;
    }
    static std::array<u32, 256 * 192>& picture(Gpu3D& g) { return g.renderer_.pk_picture(); }

    static bool drawing(const Gpu3D& g) { return g.geometry_on_ && g.rendering_on_; }
    static u32 finishedPolygons(const Gpu3D& g) { return g.render_count_[g.render_bank_]; }
    static pk_smooth::SceneTake::State state(const Gpu3D& g)
    {
        pk_smooth::SceneTake::State s;
        s.MatrixMode = g.matrix_mode_;
        s.StackPointer = g.pos_sp_;
        s.PolygonAttr = g.polygon_attr_;
        s.TexParam = g.texparam_;
        s.TexPalette = g.texpal_;
        return s;
    }
};

} // namespace ds::gpu

using namespace ds;
using namespace ds::gpu;

namespace {

struct Smooth {
    NDS* nds = nullptr;
    std::unique_ptr<Gpu3D> shadow;
    pk_smooth::Scenes scenes;
    struct Side {
        pk_smooth::SceneTake take;
        PkSmooth3D::Geometry start {};
    } sides[2];
    int recording = 0;      // sides[recording ^ 1] is the last finished scene
    bool swapped = false;   // a scene finished since the last VBlank
    bool mid = false;       // the shadow's scene is the next one to draw
    bool midDrawn = false;  // the renderer's picture is the shadow's scene
    bool held = false;      // midPicture is that picture, put aside while a savestate is written
    std::array<u32, 256 * 192> midPicture;
};

Smooth* S = nullptr;

struct ShadowReplayer final : pk_smooth::Replayer {
    Gpu3D& main;
    Smooth::Side& side;
    bool wide = false;

    ShadowReplayer(Gpu3D& g, Smooth::Side& s) : main(g), side(s) {}
    void Begin() override { PkSmooth3D::restore(*S->shadow, side.start, main); }
    void Rewind() override { PkSmooth3D::restore(*S->shadow, side.start, main); }
    void Run(u8 command, const pk_smooth::RecordEntry* words, u32 numWords) override
    {
        u32 params[32];
        for (u32 i = 0; i < numWords; i++) params[i] = words[i].Param;
        PkSmooth3D::run(*S->shadow, command, params);
    }
    void SetVertex(s16 x, s16 y, s16 z) override { PkSmooth3D::vertex(*S->shadow, x, y, z); }
    const s32* ClipMatrix() override { return PkSmooth3D::clip(*S->shadow); }
    const s32* PositionMatrix() override { return PkSmooth3D::position(*S->shadow); }
    void BeginDraw() override
    {
        wide = main.wide_submit_hook != nullptr;
        if (!wide) return;
        S->shadow->wide_submit_hook = main.wide_submit_hook;
        S->shadow->wide_hook_user = main.wide_hook_user;
        pk_nds_dsp_wide_mid_begin();
    }
    bool EndDraw() override
    {
        if (wide) {
            S->shadow->wide_submit_hook = nullptr;
            pk_nds_dsp_wide_mid_end(main.flush_attr());
        }
        return PkSmooth3D::complete(*S->shadow);
    }
};

void onRecord(u8 command, const u32* params, u32 num, void*)
{
    pk_smooth::SceneTake& take = S->sides[S->recording].take;
    if (!num) take.Add(command, 0);
    for (u32 i = 0; i < num; i++) take.Add(command, params[i]);
}

void onSwap(Gpu3D& g, void*)
{
    S->swapped = true;
    S->recording ^= 1;
    Smooth::Side& side = S->sides[S->recording];
    PkSmooth3D::take(side.start, g);
    side.take.Begin(PkSmooth3D::state(g));
}

void onVBlank(Gpu3D& g, void*)
{
    S->mid = false;
    const bool drawing = PkSmooth3D::drawing(g), swapped = S->swapped;
    S->swapped = false;
    S->scenes.VBlank(drawing, swapped, S->nds->gpu.pk_capcnt());
    if (!drawing || !swapped) return;
    Smooth::Side& side = S->sides[S->recording ^ 1];
    ShadowReplayer replayer(g, side);
    if (!S->scenes.Finish(side.take, replayer, PkSmooth3D::finishedPolygons(g))) return;
    PkSmooth3D::finish(*S->shadow, g.flush_attr());
    S->mid = true;
    pk_nds_dsp_wide_mid_show(true);
}

// Line 215: the scene to draw instead of the game's, if any.
const Gpu3D* onRender(Gpu3D& g, void*)
{
    S->midDrawn = false;
    if (!S->mid) return nullptr;
    // a capture armed by now gets the game's scene
    if (pk_smooth::Scenes::Captures3D(S->nds->gpu.pk_capcnt())) {
        S->mid = false;
        pk_nds_dsp_wide_mid_show(false);
        S->scenes.TakenBack();
        return nullptr;
    }
    PkSmooth3D::aboutToRender(*S->shadow, g);
    S->midDrawn = true;
    return S->shadow.get();
}

// Line 0, before the frame takes the renderer's picture: a capture armed since line 215 gets the game's scene too.
void onLatch(Gpu3D& g, void*)
{
    if (!S->midDrawn || !pk_smooth::Scenes::Captures3D(S->nds->gpu.pk_capcnt())) return;
    PkSmooth3D::drawReal(g);
    S->midDrawn = false;
    if (!S->mid) return;
    S->mid = false;
    pk_nds_dsp_wide_mid_show(false);   // the margins are drawn after this
    S->scenes.TakenBack();
}

void attach(Gpu3D& g, bool on)
{
    g.smooth_record_hook = on ? onRecord : nullptr;
    g.smooth_swap_hook = on ? onSwap : nullptr;
    g.smooth_vblank_hook = on ? onVBlank : nullptr;
    g.smooth_render_hook = on ? onRender : nullptr;
    g.smooth_latch_hook = on ? onLatch : nullptr;
}

} // namespace

void pk_nds_dsp_smooth_set(NDS* nds, bool on)
{
    if (S && (!on || S->nds != nds)) {
        Gpu3D& g = S->nds->gpu3d;
        attach(g, false);
        g.sync_raster();              // it may be drawing the shadow's scene
        if (S->midDrawn) PkSmooth3D::drawReal(g);   // a savestate before the next frame has no hook to put it right
        g.note_raster_skipped();      // the next frame is drawn whatever changed
        if (S->mid) pk_nds_dsp_wide_mid_show(false);
        delete S;
        S = nullptr;
    }
    if (!on || !nds || S) return;
    // No memory for the second scene: the game stays at its own rate.
    try {
        S = new Smooth;
        S->nds = nds;
        S->shadow = std::make_unique<Gpu3D>(*nds);
    } catch (const std::bad_alloc&) {
        delete S;
        S = nullptr;
        return;
    }
    attach(nds->gpu3d, true);
}

void pk_nds_dsp_smooth_counts(int out[PK_SMOOTH_COUNT])
{
    if (S) S->scenes.TakeCounts(out);
    else std::fill(out, out + PK_SMOOTH_COUNT, 0);
}

void pk_nds_dsp_smooth_saving(bool on)
{
    if (!S) return;
    Gpu3D& g = S->nds->gpu3d;
    if (on && S->midDrawn) {
        S->midPicture = PkSmooth3D::picture(g);
        S->held = true;
        PkSmooth3D::drawReal(g);
    } else if (!on && S->held) {
        PkSmooth3D::picture(g) = S->midPicture;   // the frame about to show it goes on with it
        S->held = false;
    }
}
