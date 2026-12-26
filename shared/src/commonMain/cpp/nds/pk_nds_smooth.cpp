// DS 60 FPS (docs/plans/ds-60fps.md): the DS games draw their overworld's 3D every other frame. On the frame a new scene
// B arrives, this shows scene B's own geometry seen from a camera halfway between scene A's and B's; the next frame shows
// the real B. Only the 3D is a frame late; the 2D layers aren't touched.
//
// Ported from melonadeDS (NeytotheNey's GPL-3.0 fork of melonDS Android, its core's GPU3D_HalfCamera.cpp, mode 4), onto
// our melonDS 1.1 through hooks in GPU3D (melonds-pokedaisy.patch), without its logging and its own renderers' parts.
//
// The scene's FIFO words are recorded as they run, with the geometry state at its start, and replayed into a second
// GPU3D (the shadow: its own matrices and polygon / vertex RAM, never serialized, reaching nothing of the NDS), so
// lighting, texture coordinates, strips and clipping come out of melonDS's own code. The camera is the position-mode
// MTX_LOAD_4x3 with the most vertices under it; every load of it in B is replaced by the average with A's, and loads close
// to it move by the same amount. Characters (a few vertices after an MTX_MULT_4x3, under the camera) that moved are paired
// with the last scene's, closest on screen first, same palette and texture first, and get the average placement.
// NitroSystem's billboard commands (Platinum's SBC BB / BBY) read the position matrix back on the CPU and send it as a
// load: its translation is taken from the shadow at that point instead.
//
// What a scene holds and how it's replayed is pk_nds_smooth_scene.h, shared with DSperate; this file is melonDS's hooks.
//
// Never shown into display capture (the capture would put it in VRAM, which is game state), nor kept in a savestate.

#include "pk_nds_smooth.h"
#include "pk_nds_smooth_scene.h"
#include "pk_nds_wide.h"

#include <algorithm>
#include <array>
#include <cstring>
#include <memory>

#include "GPU.h"
#include "GPU3D.h"
#include "NDS.h"

using namespace melonDS; // Polygon is written melonDS::Polygon: windows.h has a Polygon() of its own

namespace {

constexpr u32 RenderListSize = 2048;

// a renderer that draws nothing, for the shadow
class NullRenderer3D : public Renderer3D
{
public:
    NullRenderer3D() : Renderer3D(false) {}
    void Reset(GPU&) override {}
    void RenderFrame(GPU&) override {}
    u32* GetLine(int) override { return Line; }
private:
    u32 Line[256] {};
};

// what replay needs from the GPU3D at the start of a scene, by the same names
struct GeometryState
{
    u32 MatrixMode;
    s32 ProjMatrix[16], PosMatrix[16], VecMatrix[16], TexMatrix[16];
    u32 Viewport[6];
    s32 ProjMatrixStack[16], PosMatrixStack[32][16], VecMatrixStack[32][16], TexMatrixStack[16];
    s32 ProjMatrixStackPointer, PosMatrixStackPointer, TexMatrixStackPointer;
    u32 PolygonMode;
    s16 CurVertex[3];
    u8 VertexColor[3];
    s16 TexCoords[2], RawTexCoords[2], Normal[3];
    s16 LightDirection[4][3];
    s32 SpecRecip[4];
    u8 LightColor[4][3];
    u8 MatDiffuse[3], MatAmbient[3], MatSpecular[3], MatEmission[3];
    bool UseShininessTable;
    u8 ShininessTable[128];
    u32 PolygonAttr, CurPolygonAttr, TexParam, TexPalette;
    Vertex TempVertexBuffer[4];
    u32 VertexNum, VertexNumInPoly, NumConsecutivePolygons;
    u32 ExecParams[32];
    u32 ExecParamCount;
    // the polygons of a scene are built with the last flush's attributes, not its own
    u32 FlushAttributes;
    u32 ZeroDotWLimit;
};

template <typename Dst, typename Src>
void CopyGeometry(Dst& dst, const Src& src)
{
#define COPY_FIELD(name) \
    static_assert(sizeof(dst.name) == sizeof(src.name)); \
    memcpy(&dst.name, &src.name, sizeof(dst.name))
    COPY_FIELD(MatrixMode);
    COPY_FIELD(ProjMatrix); COPY_FIELD(PosMatrix); COPY_FIELD(VecMatrix); COPY_FIELD(TexMatrix);
    COPY_FIELD(Viewport);
    COPY_FIELD(ProjMatrixStack); COPY_FIELD(PosMatrixStack); COPY_FIELD(VecMatrixStack); COPY_FIELD(TexMatrixStack);
    COPY_FIELD(ProjMatrixStackPointer); COPY_FIELD(PosMatrixStackPointer); COPY_FIELD(TexMatrixStackPointer);
    COPY_FIELD(PolygonMode);
    COPY_FIELD(CurVertex); COPY_FIELD(VertexColor); COPY_FIELD(TexCoords); COPY_FIELD(RawTexCoords); COPY_FIELD(Normal);
    COPY_FIELD(LightDirection); COPY_FIELD(SpecRecip); COPY_FIELD(LightColor);
    COPY_FIELD(MatDiffuse); COPY_FIELD(MatAmbient); COPY_FIELD(MatSpecular); COPY_FIELD(MatEmission);
    COPY_FIELD(UseShininessTable); COPY_FIELD(ShininessTable);
    COPY_FIELD(PolygonAttr); COPY_FIELD(CurPolygonAttr); COPY_FIELD(TexParam); COPY_FIELD(TexPalette);
    COPY_FIELD(TempVertexBuffer);
    COPY_FIELD(VertexNum); COPY_FIELD(VertexNumInPoly); COPY_FIELD(NumConsecutivePolygons);
    COPY_FIELD(ExecParams); COPY_FIELD(ExecParamCount);
    COPY_FIELD(FlushAttributes);
    COPY_FIELD(ZeroDotWLimit);
#undef COPY_FIELD
}

struct Smooth
{
    NDS* Nds = nullptr;
    GPU3D* Main = nullptr;

    std::unique_ptr<GPU3D> Shadow;
    pk_smooth::Scenes Scenes;
    pk_smooth::SceneTake Take;
    GeometryState Start {};

    // the render list holds the in-between scene; RealList what it had
    bool MidActive = false;
    // the renderer's last picture may be the in-between one: the next one must be drawn
    bool RedrawNext = false;
    u32 MidNumPolygons = 0, RealNumPolygons = 0;
    std::array<melonDS::Polygon*, RenderListSize> RealList {};
};

Smooth* S = nullptr;

void RestoreRealScene()
{
    GPU3D& main = *S->Main;
    std::copy(S->RealList.begin(), S->RealList.end(), main.RenderPolygonRAM.begin());
    // unless something set the count since (turning rendering off clears it)
    if (main.RenderNumPolygons == S->MidNumPolygons)
        main.RenderNumPolygons = S->RealNumPolygons;
    S->MidActive = false;
    pk_nds_wide_mid_show(false);
}

void Invalidate()
{
    if (S->MidActive)
    {
        RestoreRealScene();
        S->RedrawNext = true;
    }
    S->Take.Forget();
    S->Scenes.Forget();
}

void ResetShadow()
{
    GPU3D& shadow = *S->Shadow;
    CopyGeometry(shadow, S->Start);
    // BATTLE ZOOM's view, as the real scenes are drawn with it.
    shadow.PkZoom = S->Main->PkZoom;
    shadow.ClipMatrixDirty = true;
    shadow.LastStripPolygon = nullptr;
    shadow.DispCnt = 0;
    // as a flush leaves them: there's no timing to keep here
    shadow.CycleCount = 0;
    shadow.VertexPipeline = 0;
    shadow.NormalPipeline = 0;
    shadow.PolygonPipeline = 0;
    shadow.VertexSlotCounter = 0;
    shadow.VertexSlotsFree = 1;
    shadow.CurVertexRAM = &shadow.VertexRAM[shadow.CurRAMBank ? 6144 : 0];
    shadow.CurPolygonRAM = &shadow.PolygonRAM[shadow.CurRAMBank ? 2048 : 0];
    shadow.NumVertices = 0;
    shadow.NumPolygons = 0;
    shadow.NumOpaquePolygons = 0;
}

struct ShadowReplayer final : pk_smooth::Replayer
{
    bool Wide = false;

    void Begin() override
    {
        // the other bank each time, like the real thing, so the picture being read is never the one written
        S->Shadow->CurRAMBank ^= 1;
        ResetShadow();
    }
    void Rewind() override { ResetShadow(); }
    void Run(u8 command, const pk_smooth::RecordEntry* words, u32 numWords) override
    {
        for (u32 i = 0; i < numWords; i++)
            S->Shadow->RunEntry(command, words[i].Param);
    }
    void SetVertex(s16 x, s16 y, s16 z) override
    {
        S->Shadow->CurVertex[0] = x;
        S->Shadow->CurVertex[1] = y;
        S->Shadow->CurVertex[2] = z;
    }
    const s32* ClipMatrix() override
    {
        S->Shadow->UpdateClipMatrixForHook();
        return S->Shadow->ClipMatrix;
    }
    const s32* PositionMatrix() override { return S->Shadow->PosMatrix; }
    void BeginDraw() override
    {
        Wide = S->Main->WideSubmitHook != nullptr;
        if (!Wide)
            return;
        S->Shadow->WideSubmitHook = S->Main->WideSubmitHook;
        S->Shadow->WideHookUser = S->Main->WideHookUser;
        pk_nds_wide_mid_begin();
    }
    bool EndDraw() override
    {
        if (Wide)
        {
            S->Shadow->WideSubmitHook = nullptr;
            if (!pk_nds_wide_mid_end(S->Main->FlushAttributes))
                return false;
        }
        // bit 13 is the polygon / vertex RAM overflow
        return S->Shadow->NumPolygons > 0 && !(S->Shadow->DispCnt & (1 << 13));
    }
};

void ShowReplayedScene()
{
    GPU3D& main = *S->Main;
    GPU3D& shadow = *S->Shadow;

    std::copy(main.RenderPolygonRAM.begin(), main.RenderPolygonRAM.end(), S->RealList.begin());
    S->RealNumPolygons = main.RenderNumPolygons;

    // GPU3D::VBlank's steps: translucent polygons after the opaque ones, then Y-sorting
    auto& list = main.RenderPolygonRAM;
    u32 io = 0, it = shadow.NumOpaquePolygons;
    for (u32 i = 0; i < shadow.NumPolygons; i++)
    {
        melonDS::Polygon* poly = &shadow.CurPolygonRAM[i];
        if (poly->Translucent)
            list[it++] = poly;
        else
            list[io++] = poly;
    }
    std::stable_sort(list.begin(), list.begin() + ((main.FlushAttributes & 0x1) ? shadow.NumOpaquePolygons : shadow.NumPolygons),
        [](const melonDS::Polygon* a, const melonDS::Polygon* b) { return a->SortKey < b->SortKey; });
    main.RenderNumPolygons = shadow.NumPolygons;
    S->MidNumPolygons = shadow.NumPolygons;
    S->MidActive = true;
    pk_nds_wide_mid_show(true);
}

// ---- the hooks ----

void OnRecord(u8 command, u32 param, void*)
{
    S->Take.Add(command, param);
}

bool OnVBlank(GPU3D& main, void*)
{
    bool redraw = S->MidActive || S->RedrawNext;
    S->RedrawNext = false;
    if (S->MidActive)
        RestoreRealScene();
    S->Scenes.VBlank(main.GeometryEnabled && main.RenderingEnabled, main.FlushRequest != 0, S->Nds->GPU.GPU2D_A.CaptureCnt);
    return redraw;
}

void OnSwap(GPU3D& main, void*)
{
    ShadowReplayer shadow;
    if (S->Scenes.Finish(S->Take, shadow, main.NumPolygons))
        ShowReplayedScene();
}

void OnSceneStart(GPU3D& main, void*)
{
    CopyGeometry(S->Start, main);
    pk_smooth::SceneTake::State start;
    start.MatrixMode = main.MatrixMode;
    start.StackPointer = main.PosMatrixStackPointer;
    start.PolygonAttr = main.PolygonAttr;
    start.TexParam = main.TexParam;
    start.TexPalette = main.TexPalette;
    start.MidCommand = main.ExecParamCount != 0;
    S->Take.Begin(start);
}

void OnBeforeRender(GPU3D& main, void*)
{
    // a capture armed by now gets the game's scene
    if (!S->MidActive || !pk_smooth::Scenes::Captures3D(S->Nds->GPU.GPU2D_A.CaptureCnt))
        return;
    RestoreRealScene();
    main.RenderFrameIdentical = false;
    S->Scenes.TakenBack();
}

void OnState(GPU3D&, bool saving, melonDS::Polygon* const** list, u32* numPolygons, void*)
{
    if (saving)
    {
        if (!S->MidActive || !list)
            return;
        *list = S->RealList.data();
        if (*numPolygons == S->MidNumPolygons)
            *numPolygons = S->RealNumPolygons;
        return;
    }
    // a load or a reset: nothing recorded so far can be trusted
    Invalidate();
}

void Attach(GPU3D& gpu, bool on)
{
    gpu.SmoothRecordHook = on ? OnRecord : nullptr;
    gpu.SmoothVBlankHook = on ? OnVBlank : nullptr;
    gpu.SmoothSwapHook = on ? OnSwap : nullptr;
    gpu.SmoothSceneStartHook = on ? OnSceneStart : nullptr;
    gpu.SmoothBeforeRenderHook = on ? OnBeforeRender : nullptr;
    gpu.SmoothStateHook = on ? OnState : nullptr;
    gpu.SmoothHookUser = nullptr;
}

} // namespace

void pk_nds_smooth_set(NDS* nds, bool on)
{
    if (S && (!on || S->Nds != nds))
    {
        Invalidate();
        if (S->Main)
        {
            // the game's list is back (Invalidate); its next frame is drawn whatever changed
            S->Main->RenderFrameIdentical = false;
            Attach(*S->Main, false);
        }
        delete S;
        S = nullptr;
    }
    if (!on || !nds || S)
        return;

    S = new Smooth;
    S->Nds = nds;
    S->Main = &nds->GPU.GPU3D;
    S->Shadow = std::make_unique<GPU3D>(*nds, std::make_unique<NullRenderer3D>());
    Attach(*S->Main, true);
}

void pk_nds_smooth_counts(int out[PK_SMOOTH_COUNT])
{
    if (S)
        S->Scenes.TakeCounts(out);
    else
        std::fill(out, out + PK_SMOOTH_COUNT, 0);
}
