#pragma once
// DS 60 FPS's scenes, for every core that has it (melonDS: pk_nds_smooth.cpp, DSperate: pk_nds_dsp_smooth.cpp): what a
// recorded scene holds (its camera, its characters), whether the picture halfway from the last one can be shown, and its
// commands replayed with that camera into the core's shadow engine (Replayer). Nothing of a core's in here.
// How it works, and where it's from (melonadeDS): pk_nds_smooth.cpp's top and docs/plans/ds-60fps.md.

#include "pk_nds_smooth.h"

#include <algorithm>
#include <array>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <memory>
#include <vector>

namespace pk_smooth {

using u8 = uint8_t;
using u16 = uint16_t;
using s16 = int16_t;
using u32 = uint32_t;
using s32 = int32_t;
using u64 = uint64_t;
using s64 = int64_t;

constexpr u32 MaxRecords = 1u << 18;
constexpr u32 MaxLoads = 64;
constexpr u32 MaxLoadUses = 4096;
constexpr u32 MaxBatches = 1024;
constexpr u32 MaxReadbackLoads = 256;
// a character is one quad, this leaves room for a sprite made of a few
constexpr u32 MaxBatchVertices = 32;

// the swaps are on every other frame, 8 VBlanks in a row, ending with this one
constexpr u32 LockMask = 0xFF;
constexpr u32 LockPattern = 0x55;
// VBlanks after a capture with no in-between scenes, as a game that captures will likely do it again
constexpr u32 CaptureHoldFrames = 16;

// the two cameras have to be close for an average of the words to mean anything. a rotation word (4.12) moving by 1/8 is
// about 7 degrees a scene; a translation word (20.12) moving by 64 is 4 tiles of 16 units. past those it's a cut
constexpr s32 MaxRotationStep = 0x200;
constexpr s32 MaxTranslationStep = 0x40000;
// how far a readback load can be from what the replay reads back, past half the camera's step
constexpr s32 MaxReadbackObjectStep = 6 * 0x1000;
// a load counts as the camera too if its rotation is this close to the camera's
constexpr s32 MaxNearRotation = 0x200;
// what a walking object can do in one scene on screen, in clip units of the 256x192 view (10 and 8 native pixels)
constexpr double MaxWalkX = 10.0 / 128.0;
constexpr double MaxWalkY = 8.0 / 96.0;
constexpr u32 MaxPairCandidates = 1u << 14;
// 90% of the scene's vertices have to be under one load
constexpr u32 MinSharePercent = 90;

constexpr u64 HashSeed = 0x243F6A8885A308D3ULL;

inline u64 Mix(u64 hash, u64 value)
{
    hash = (hash ^ value) * 0x9E3779B97F4A7C15ULL;
    return hash ^ (hash >> 29);
}

inline s64 WordDistance(s32 a, s32 b) { return std::abs((s64)a - b); }
inline s32 HalfWayFromTo(s32 from, s32 to) { return (s32)(((s64)to - from) >> 1); }

inline u32 NumParams(u8 command)
{
    // melonDS's CmdNumParams for the commands a game can send; 0 for the rest (as melonDS counts them: one word)
    switch (command)
    {
    case 0x10: case 0x12: case 0x13: case 0x14: return 1;
    case 0x16: return 16;
    case 0x17: return 12;
    case 0x18: return 16;
    case 0x19: return 12;
    case 0x1A: return 9;
    case 0x1B: case 0x1C: return 3;
    case 0x20: case 0x21: case 0x22: return 1;
    case 0x23: return 2;
    case 0x24: case 0x25: case 0x26: case 0x27: case 0x28: return 1;
    case 0x29: case 0x2A: case 0x2B: return 1;
    case 0x30: case 0x31: case 0x32: case 0x33: return 1;
    case 0x34: return 32;
    case 0x40: return 1;
    case 0x50: return 1;
    case 0x60: return 1;
    case 0x70: return 3;
    case 0x71: return 2;
    case 0x72: return 1;
    default: return 0;
    }
}

// NitroSystem's billboard commands send MTX_MODE 0, PUSH, IDENTITY, read CLIPMTX_RESULT on the CPU, then POP, MTX_MODE 1
// or 2 and an MTX_LOAD_4x3 whose translation is that matrix's. this walks them, step 5 being the load
inline u32 NextReadbackStep(u32 step, u8 command, u32 param)
{
    if (command == 0x00)
        return step;
    u32 matrixMode = param & 0x3;
    if (step == 1 && command == 0x11) return 2;
    if (step == 2 && command == 0x15) return 3;
    if (step == 3 && command == 0x12) return 4;
    if (step == 4 && command == 0x10 && (matrixMode == 1 || matrixMode == 2)) return 5;
    return command == 0x10 && matrixMode == 0 ? 1 : 0;
}

struct SceneInfo
{
    struct Load
    {
        u64 Hash;
        u32 Vertices;
        s32 Words[12];
        bool Is4x3;
        bool IsCameraLike;
        bool IsReadback;
    };
    struct ReadbackLoad { u32 Index; };
    struct LoadUse { u32 Index; u32 Load; };
    struct Batch
    {
        u64 Key;    // the words, the shape and what it's drawn with
        u64 Shape;  // the primitive types and vertex count
        u32 Index;  // the MTX_MULT_4x3's first word in the records
        u32 EndIndex;
        s32 Words[12];
        s32 Load;
        u32 Vertices;
        // as of its first vertex. the attributes leave out the alpha, which can fade; the texture its address,
        // which an animation frame changes
        u32 Attr, TexFormat, TexAddress, Palette;
    };

    bool IsValid = false;
    u32 NumVertices = 0;
    s32 TopLoad = -1;
    u32 NumLoads = 0, NumLoadUses = 0, NumBatches = 0, NumReadbackLoads = 0;
    std::array<ReadbackLoad, MaxReadbackLoads> ReadbackLoads {};
    std::array<Load, MaxLoads> Loads {};
    std::array<LoadUse, MaxLoadUses> LoadUses {};
    std::array<Batch, MaxBatches> Batches {};
    std::array<u64, MaxBatches> BatchKeys {}; // sorted

    const Load* Top() const { return TopLoad >= 0 ? &Loads[TopLoad] : nullptr; }
    bool HasLoad(u64 hash) const
    {
        for (u32 i = 0; i < NumLoads; i++)
            if (Loads[i].Hash == hash)
                return true;
        return false;
    }
    bool IsShareEnough() const
    {
        const Load* top = Top();
        return top && top->Is4x3 && (u64)top->Vertices * 100 >= (u64)NumVertices * MinSharePercent;
    }
};

struct RecordEntry { u32 Param; u8 Command; };

struct PairCandidate { s64 Distance; u16 Current, Previous; };
struct KeyEntry { u64 Key; u16 Index; };

// one scene's commands: a word each, a command with no parameters one too
struct SceneTake
{
    // the geometry state at the scene's start that reading it needs
    struct State
    {
        u32 MatrixMode = 0;
        s32 StackPointer = 0;
        u32 PolygonAttr = 0, TexParam = 0, TexPalette = 0;
        bool MidCommand = false; // it began between a command's words
    };

    std::unique_ptr<RecordEntry[]> Records { new RecordEntry[MaxRecords] };
    u32 NumRecords = 0;
    bool Overflowed = false;
    State Start;
    bool HasStart = false;

    void Add(u8 command, u32 param)
    {
        if (NumRecords < MaxRecords)
            Records[NumRecords++] = { param, command };
        else
            Overflowed = true;
    }
    void Begin(const State& start)
    {
        Start = start;
        HasStart = true;
        NumRecords = 0;
        Overflowed = false;
    }
    void Forget()
    {
        HasStart = false;
        NumRecords = 0;
        Overflowed = false;
    }
};

// the core's shadow engine: its own matrices and polygons, reaching nothing of the game's
struct Replayer
{
    virtual ~Replayer() = default;
    virtual void Begin() = 0;   // new polygon lists, never the ones being drawn, and the state at the scene's start
    virtual void Rewind() = 0;  // the state at the scene's start again, before anything was drawn
    virtual void Run(u8 command, const RecordEntry* words, u32 numWords) = 0;
    virtual void SetVertex(s16 x, s16 y, s16 z) = 0;
    virtual const s32* ClipMatrix() = 0;
    virtual const s32* PositionMatrix() = 0;
    virtual void BeginDraw() = 0;
    // false when the scene can't be shown: nothing drawn, or not all of it (a hole would be worse than no picture)
    virtual bool EndDraw() = 0;
};

class Scenes
{
public:
    int Counts[PK_SMOOTH_COUNT] {};

    Scenes()
    {
        Infos[0] = std::make_unique<SceneInfo>();
        Infos[1] = std::make_unique<SceneInfo>();
        MovingCurrent.reset(new u16[MaxBatches]);
        MovingPrevious.reset(new u16[MaxBatches]);
        Partner.reset(new s16[MaxBatches]);
        BatchClips.reset(new std::array<s32, 16>[MaxBatches]);
        IsExtra.reset(new bool[MaxBatches]);
        IsPartnerUsed.reset(new bool[MaxBatches]);
    }

    void Forget()
    {
        History = 0;
        Infos[0]->IsValid = false;
        Infos[1]->IsValid = false;
        NumMovingCurrent = NumMovingPrevious = 0;
        FramesSinceCapture = 0;
    }

    // a display capture that reads the 3D: source B alone (the 2D's VRAM / FIFO) never does
    static bool Captures3D(u32 captureCnt) { return (captureCnt & (1u << 31)) && ((captureCnt >> 29) & 0x3) != 1; }

    // every VBlank, before Finish. drawing: the 3D's geometry and rendering are both on
    void VBlank(bool drawing, bool swapped, u32 captureCnt)
    {
        if (!drawing)
        {
            History = 0;
            return;
        }
        History = (History << 1) | (swapped ? 1 : 0);
        // a capture already armed for the next frame
        if (Captures3D(captureCnt))
            FramesSinceCapture = 0;
        if (FramesSinceCapture < CaptureHoldFrames)
            FramesSinceCapture++;
    }

    // a scene ended with this VBlank: true when the one halfway to it is in the shadow, to be shown first
    bool Finish(SceneTake& take, Replayer& shadow, u32 numPolygons)
    {
        Take = &take;
        SceneInfo& current = *Infos[Bank];
        const SceneInfo& previous = *Infos[Bank ^ 1];
        Counts[PK_SMOOTH_SCENES]++;

        Analyze(current);
        if (current.IsValid && previous.IsValid)
        {
            NumMovingCurrent = FindExtraBatches(current, previous, MovingCurrent.get());
            NumMovingPrevious = FindExtraBatches(previous, current, MovingPrevious.get());
        }
        else
            NumMovingCurrent = NumMovingPrevious = 0;

        int reason = Decide(current, previous, numPolygons);
        if (reason < 0 && !Replay(shadow, current, previous))
            reason = PK_SMOOTH_FULL;
        Counts[reason < 0 ? (int)PK_SMOOTH_SHOWN : reason]++;
        Bank ^= 1;
        return reason < 0;
    }

    // the in-between scene was taken back before it was drawn: a capture was armed since
    void TakenBack()
    {
        FramesSinceCapture = 0;
        if (Counts[PK_SMOOTH_SHOWN])
            Counts[PK_SMOOTH_SHOWN]--;
        Counts[PK_SMOOTH_CAPTURE]++;
    }

    void TakeCounts(int out[PK_SMOOTH_COUNT])
    {
        std::copy(Counts, Counts + PK_SMOOTH_COUNT, out);
        std::fill(Counts, Counts + PK_SMOOTH_COUNT, 0);
    }

private:
    SceneTake* Take = nullptr;
    std::array<std::unique_ptr<SceneInfo>, 2> Infos;
    u32 Bank = 0;

    // moving batches, as indices into the scene's batches, and the current ones' partners
    std::unique_ptr<u16[]> MovingCurrent, MovingPrevious;
    u32 NumMovingCurrent = 0, NumMovingPrevious = 0;
    std::unique_ptr<s16[]> Partner;
    std::unique_ptr<std::array<s32, 16>[]> BatchClips;
    std::unique_ptr<bool[]> IsExtra, IsPartnerUsed;
    std::vector<KeyEntry> KeyOrder;
    std::vector<PairCandidate> Candidates;
    s64 ReadbackBound = 0;

    u32 History = 0;
    u32 FramesSinceCapture = 0;

    // the matrix a vertex is under comes from a load in this scene, or it isn't counted as any load's: a load sent before
    // the scene isn't in the stream, so it can't be replaced, and it counts against the share
    void Analyze(SceneInfo& scene)
    {
        scene.IsValid = false;
        scene.NumVertices = 0;
        scene.TopLoad = -1;
        scene.NumLoads = scene.NumLoadUses = scene.NumBatches = scene.NumReadbackLoads = 0;

        if (!Take->HasStart || Take->Overflowed || Take->Start.MidCommand)
            return;

        const RecordEntry* records = Take->Records.get();
        const u32 numRecords = Take->NumRecords;

        constexpr s32 NoLoad = -1;
        s32 currentLoad = NoLoad, lastLoad = NoLoad;
        std::array<s32, 32> stack;
        stack.fill(NoLoad);
        u32 matrixMode = Take->Start.MatrixMode;
        s32 stackPointer = Take->Start.StackPointer;

        u32 readbackStep = 0;
        bool readbackPending = false, pendingListed = false;
        s32 pendingLoad = NoLoad;

        u32 currentAttr = Take->Start.PolygonAttr;
        u32 currentTexParam = Take->Start.TexParam;
        u32 currentPalette = Take->Start.TexPalette;

        u32 i = 0;
        bool batchOpen = false;
        SceneInfo::Batch batch {};

        auto closeBatch = [&]() {
            if (batchOpen && batch.Vertices > 0 && batch.Vertices <= MaxBatchVertices && scene.NumBatches < MaxBatches)
            {
                batch.Shape = Mix(batch.Shape, batch.Vertices);
                batch.EndIndex = i;
                batch.Key = batch.Shape;
                for (s32 word : batch.Words)
                    batch.Key = Mix(batch.Key, (u32)word);
                // what's drawn counts too, so a character on the exact spot of a grass tuft isn't taken for it
                batch.Key = Mix(Mix(Mix(Mix(batch.Key, batch.Attr), batch.TexFormat), batch.TexAddress), batch.Palette);
                scene.Batches[scene.NumBatches++] = batch;
            }
            batchOpen = false;
        };
        auto confirmReadback = [&]() {
            if (readbackPending && pendingLoad != NoLoad)
                scene.Loads[pendingLoad].IsReadback = true;
            readbackPending = false;
        };

        while (i < numRecords)
        {
            u8 command = records[i].Command;
            u32 numWords = std::max<u32>(NumParams(command), 1);
            if (i + numWords > numRecords)
                return;
            // a command's words are together in the FIFO, unless the game wrote something odd
            for (u32 j = 1; j < numWords; j++)
                if (records[i + j].Command != command)
                    return;

            bool positionMode = matrixMode == 1 || matrixMode == 2;
            u32 param = records[i].Param;

            bool readbackLoad = readbackStep == 5 && command == 0x17;
            readbackStep = NextReadbackStep(readbackStep, command, param);

            // the billboard's other flush paths send some other matrix in this load and the read back translation in an
            // MTX_MULT_4x3 after it, which is left alone
            if (readbackPending && command != 0x00)
            {
                if (command == 0x19 && positionMode)
                {
                    readbackPending = false;
                    if (pendingListed)
                        scene.NumReadbackLoads--;
                }
                else
                    confirmReadback();
            }

            switch (command)
            {
            case 0x10:
                matrixMode = param & 0x3;
                break;
            case 0x11:
                if (positionMode)
                {
                    stack[stackPointer & 0x1F] = currentLoad;
                    stackPointer = (stackPointer + 1) & 0x3F;
                }
                break;
            case 0x12:
                if (positionMode)
                {
                    closeBatch();
                    stackPointer = (stackPointer - ((s32)(param << 26) >> 26)) & 0x3F;
                    currentLoad = stack[stackPointer & 0x1F];
                }
                break;
            case 0x13:
                if (positionMode)
                    stack[param & 0x1F] = currentLoad;
                break;
            case 0x14:
                if (positionMode)
                {
                    closeBatch();
                    currentLoad = stack[param & 0x1F];
                }
                break;
            case 0x15:
                if (positionMode)
                {
                    closeBatch();
                    currentLoad = NoLoad;
                }
                break;
            case 0x16:
            case 0x17:
                if (positionMode)
                {
                    // a billboard's load is part of the batch its placement started: that's what gets paired
                    if (!readbackLoad)
                        closeBatch();

                    pendingListed = readbackLoad && scene.NumReadbackLoads < MaxReadbackLoads;
                    if (pendingListed)
                        scene.ReadbackLoads[scene.NumReadbackLoads++].Index = i;

                    u64 hash = HashSeed + command;
                    for (u32 j = 0; j < numWords; j++)
                        hash = Mix(hash, records[i + j].Param);

                    s32 found = NoLoad;
                    if (lastLoad != NoLoad && scene.Loads[lastLoad].Hash == hash)
                        found = lastLoad;
                    for (u32 j = 0; found == NoLoad && j < scene.NumLoads; j++)
                        if (scene.Loads[j].Hash == hash)
                            found = (s32)j;
                    if (found == NoLoad && scene.NumLoads < MaxLoads)
                    {
                        found = (s32)scene.NumLoads++;
                        SceneInfo::Load& load = scene.Loads[found];
                        load.Hash = hash;
                        load.Vertices = 0;
                        load.Is4x3 = command == 0x17;
                        load.IsCameraLike = false;
                        load.IsReadback = false;
                        if (command == 0x17)
                            for (u32 j = 0; j < 12; j++)
                                load.Words[j] = (s32)records[i + j].Param;
                    }

                    currentLoad = found;
                    lastLoad = found;
                    if (readbackLoad)
                    {
                        readbackPending = true;
                        pendingLoad = found;
                    }
                    if (found != NoLoad && command == 0x17)
                    {
                        // too many to replace them all: it can't be interpolated
                        if (scene.NumLoadUses >= MaxLoadUses)
                            return;
                        scene.LoadUses[scene.NumLoadUses++] = { i, (u32)found };
                    }
                }
                break;
            case 0x19:
                if (positionMode)
                {
                    closeBatch();
                    batchOpen = true;
                    batch = {};
                    batch.Index = i;
                    batch.Load = currentLoad;
                    batch.Shape = HashSeed;
                    for (u32 j = 0; j < 12; j++)
                        batch.Words[j] = (s32)records[i + j].Param;
                }
                break;
            case 0x29: currentAttr = param; break;
            case 0x2A: currentTexParam = param; break;
            case 0x2B: currentPalette = param; break;
            case 0x40:
                if (batchOpen)
                    batch.Shape = Mix(batch.Shape, param);
                break;
            case 0x23: case 0x24: case 0x25: case 0x26: case 0x27: case 0x28:
                scene.NumVertices++;
                if (currentLoad != NoLoad)
                    scene.Loads[currentLoad].Vertices++;
                // the shape is the primitive type and vertex count, not the scale or the vertex words: an animation frame
                // can change the size, and replay keeps B's size and vertices anyway
                if (batchOpen)
                {
                    if (batch.Vertices == 0)
                    {
                        batch.Attr = currentAttr & ~0x001F0000u;
                        batch.TexFormat = currentTexParam & 0xFFFF0000u;
                        batch.TexAddress = currentTexParam & 0xFFFFu;
                        batch.Palette = currentPalette;
                    }
                    batch.Vertices++;
                }
                break;
            default:
                break;
            }
            i += numWords;
        }
        closeBatch();
        confirmReadback();

        for (u32 j = 0; j < scene.NumLoads; j++)
            if (scene.TopLoad < 0 || scene.Loads[j].Vertices > scene.Loads[scene.TopLoad].Vertices)
                scene.TopLoad = (s32)j;

        if (const SceneInfo::Load* top = scene.Top(); top && top->Is4x3)
        {
            for (u32 j = 0; j < scene.NumLoads; j++)
            {
                SceneInfo::Load& load = scene.Loads[j];
                if (!load.Is4x3)
                    continue;
                load.IsCameraLike = true;
                for (u32 k = 0; k < 9; k++)
                    load.IsCameraLike = load.IsCameraLike && WordDistance(load.Words[k], top->Words[k]) <= MaxNearRotation;
                for (u32 k = 9; k < 12; k++)
                    load.IsCameraLike = load.IsCameraLike && WordDistance(load.Words[k], top->Words[k]) <= MaxTranslationStep;
            }
        }

        scene.IsValid = true;

        // only batches over the camera can be characters
        u32 kept = 0;
        for (u32 j = 0; j < scene.NumBatches; j++)
        {
            const SceneInfo::Batch& candidate = scene.Batches[j];
            if (candidate.Load != NoLoad && scene.Loads[candidate.Load].IsCameraLike)
            {
                scene.Batches[kept] = candidate;
                scene.BatchKeys[kept] = candidate.Key;
                kept++;
            }
        }
        scene.NumBatches = kept;
        std::sort(scene.BatchKeys.begin(), scene.BatchKeys.begin() + kept);
    }

    // by counts, not just presence: of the batches with one key, the ones beyond how many the other scene has are moving (a
    // character arriving on the spot of a tuft that's still there is one more of that key). the earliest count as the ones
    // that stayed. returns how many, in the order they were sent
    u32 FindExtraBatches(const SceneInfo& scene, const SceneInfo& other, u16* moving)
    {
        KeyOrder.resize(scene.NumBatches);
        for (u32 i = 0; i < scene.NumBatches; i++)
        {
            KeyOrder[i] = { scene.Batches[i].Key, (u16)i };
            IsExtra[i] = false;
        }
        std::sort(KeyOrder.begin(), KeyOrder.end(), [](const KeyEntry& a, const KeyEntry& b) {
            return a.Key != b.Key ? a.Key < b.Key : a.Index < b.Index;
        });
        const u64* otherBegin = other.BatchKeys.data();
        const u64* otherEnd = otherBegin + other.NumBatches;
        for (u32 i = 0; i < scene.NumBatches;)
        {
            u32 end = i;
            while (end < scene.NumBatches && KeyOrder[end].Key == KeyOrder[i].Key)
                end++;
            auto range = std::equal_range(otherBegin, otherEnd, KeyOrder[i].Key);
            u32 inOther = (u32)(range.second - range.first);
            for (u32 j = i + inOther; j < end; j++)
                IsExtra[KeyOrder[j].Index] = true;
            i = end;
        }
        u32 count = 0;
        for (u32 i = 0; i < scene.NumBatches; i++)
            if (IsExtra[i])
                moving[count++] = (u16)i;
        return count;
    }

    int Decide(const SceneInfo& current, const SceneInfo& previous, u32 numPolygons) const
    {
        if ((History & LockMask) != LockPattern)
            return PK_SMOOTH_NOT_LOCKED;
        // the next frame could capture the 3D into VRAM: the game can read it back or draw with it, and it's in savestates
        if (FramesSinceCapture < CaptureHoldFrames)
            return PK_SMOOTH_CAPTURE;
        if (!current.IsValid || !previous.IsValid)
            return PK_SMOOTH_STREAM;
        if (numPolygons == 0)
            return PK_SMOOTH_EMPTY;
        if (!current.IsShareEnough() || !previous.IsShareEnough())
            return PK_SMOOTH_SHARE;

        const SceneInfo::Load& a = *previous.Top();
        const SceneInfo::Load& b = *current.Top();
        if (a.Hash == b.Hash)
        {
            if (NumMovingCurrent == 0)
                return PK_SMOOTH_STILL;
        }
        else
        {
            for (u32 i = 0; i < 12; i++)
                if (WordDistance(a.Words[i], b.Words[i]) > (i < 9 ? MaxRotationStep : MaxTranslationStep))
                    return PK_SMOOTH_FAR;
        }
        return -1;
    }

    void PatchCamera(const SceneInfo& current, const SceneInfo& previous)
    {
        const SceneInfo::Load& a = *previous.Top();
        const SceneInfo::Load& b = *current.Top();
        if (a.Hash == b.Hash)
            return;

        s32 delta[12];
        for (u32 i = 0; i < 12; i++)
            delta[i] = HalfWayFromTo(b.Words[i], a.Words[i]);

        u32 topIndex = (u32)current.TopLoad;
        for (u32 i = 0; i < current.NumLoadUses; i++)
        {
            const SceneInfo::LoadUse& use = current.LoadUses[i];
            const SceneInfo::Load& load = current.Loads[use.Load];
            if (!load.IsCameraLike)
                continue;
            if (use.Load != topIndex)
            {
                // FixReadbackLoad has the real answer for its translation, and its rotation doesn't follow the camera
                if (load.IsReadback)
                    continue;
                // the same words in both scenes aren't following the camera (a HUD or an effect): moving them would shake
                // them. the exception is the last scene's camera itself, sent a scene late
                if (load.Hash != a.Hash && previous.HasLoad(load.Hash))
                    continue;
            }
            for (u32 j = 0; j < 12; j++)
                Take->Records[use.Index + j].Param = (u32)load.Words[j] + (u32)delta[j];
        }
    }

    static bool IsNearOnScreen(const s32* clip, const s32* wordsA, const s32* wordsB)
    {
        // the batches' origins in clip space: the multiply's translation on top of the current clip matrix
        auto project = [clip](const s32* words, double& x, double& y) {
            double px = words[9], py = words[10], pz = words[11];
            double clipX = px * clip[0] + py * clip[4] + pz * clip[8] + 4096.0 * clip[12];
            double clipY = px * clip[1] + py * clip[5] + pz * clip[9] + 4096.0 * clip[13];
            double clipW = px * clip[3] + py * clip[7] + pz * clip[11] + 4096.0 * clip[15];
            if (clipW <= 0.0)
                return false;
            x = clipX / clipW;
            y = clipY / clipW;
            return true;
        };
        double ax, ay, bx, by;
        if (!project(wordsA, ax, ay) || !project(wordsB, bx, by))
            return false;
        return std::abs(ax - bx) <= MaxWalkX && std::abs(ay - by) <= MaxWalkY;
    }

    // the matrix each moving batch's multiply goes on top of, by running only the matrix commands
    void CaptureBatchClips(Replayer& shadow, const SceneInfo& current)
    {
        u32 nextMoving = 0, i = 0;
        while (i < Take->NumRecords && nextMoving < NumMovingCurrent)
        {
            u8 command = Take->Records[i].Command;
            u32 numWords = std::max<u32>(NumParams(command), 1);
            if (i == current.Batches[MovingCurrent[nextMoving]].Index)
            {
                memcpy(BatchClips[nextMoving].data(), shadow.ClipMatrix(), sizeof(s32) * 16);
                nextMoving++;
            }
            if (command >= 0x10 && command <= 0x1C)
                shadow.Run(command, &Take->Records[i], numWords);
            i += numWords;
        }
    }

    // the order of appearance says nothing: an effect that comes or goes next to a character shifts it, and a grass tuft is
    // the same quad as the character walking through it. so the closest pair goes first, among the ones with the same palette
    // and texture, then the same palette, then the rest; one too far on screen can't take part
    void MatchMoving(const SceneInfo& current, const SceneInfo& previous)
    {
        for (u32 i = 0; i < NumMovingCurrent; i++)
            Partner[i] = -1;
        for (u32 i = 0; i < NumMovingPrevious; i++)
            IsPartnerUsed[i] = false;
        if ((u64)NumMovingCurrent * NumMovingPrevious > MaxPairCandidates)
            return;

        for (u32 tier = 0; tier < 3; tier++)
        {
            Candidates.clear();
            for (u32 i = 0; i < NumMovingCurrent; i++)
            {
                if (Partner[i] >= 0)
                    continue;
                const SceneInfo::Batch& b = current.Batches[MovingCurrent[i]];
                for (u32 k = 0; k < NumMovingPrevious; k++)
                {
                    if (IsPartnerUsed[k])
                        continue;
                    const SceneInfo::Batch& a = previous.Batches[MovingPrevious[k]];
                    if (a.Shape != b.Shape || a.Attr != b.Attr || a.TexFormat != b.TexFormat)
                        continue;
                    if (tier == 0 && a.TexAddress != b.TexAddress)
                        continue;
                    if (tier <= 1 && a.Palette != b.Palette)
                        continue;
                    // a sprite mirrored by its matrix goes from 1 to -1 in a word, which averages to a flat quad
                    bool rotationClose = true;
                    for (u32 j = 0; j < 9; j++)
                        rotationClose = rotationClose && WordDistance(a.Words[j], b.Words[j]) <= MaxRotationStep;
                    if (!rotationClose || !IsNearOnScreen(BatchClips[i].data(), a.Words, b.Words))
                        continue;
                    s64 distance = 0;
                    for (u32 j = 9; j < 12; j++)
                        distance = std::max(distance, WordDistance(a.Words[j], b.Words[j]));
                    Candidates.push_back({ distance, (u16)i, (u16)k });
                }
            }
            std::sort(Candidates.begin(), Candidates.end(), [](const PairCandidate& x, const PairCandidate& y) {
                if (x.Distance != y.Distance)
                    return x.Distance < y.Distance;
                return x.Current != y.Current ? x.Current < y.Current : x.Previous < y.Previous;
            });
            for (const PairCandidate& c : Candidates)
            {
                if (Partner[c.Current] >= 0 || IsPartnerUsed[c.Previous])
                    continue;
                Partner[c.Current] = (s16)c.Previous;
                IsPartnerUsed[c.Previous] = true;
            }
        }
    }

    bool PairBatch(u32 movingIndex, const SceneInfo& current, const SceneInfo& previous)
    {
        const SceneInfo::Batch& b = current.Batches[MovingCurrent[movingIndex]];
        s32 partner = Partner[movingIndex];
        if (partner < 0)
        {
            Counts[PK_SMOOTH_UNPAIRED]++;
            return false;
        }
        const SceneInfo::Batch& a = previous.Batches[MovingPrevious[partner]];
        for (u32 j = 0; j < 12; j++)
            Take->Records[b.Index + j].Param = (u32)b.Words[j] + (u32)HalfWayFromTo(b.Words[j], a.Words[j]);
        Counts[PK_SMOOTH_PAIRED]++;
        return true;
    }

    // the game worked this translation out on the CPU from the position matrix it read back, so its words carry B's camera.
    // the shadow has that matrix here with the halfway camera and the paired placement: what the game would have sent.
    // the rotation and scale stay B's
    void FixReadbackLoad(Replayer& shadow, u32 recordIndex)
    {
        const s32* matrix = shadow.PositionMatrix();
        const u32 wordIndex = recordIndex + 9;
        s64 distance = 0;
        for (u32 j = 0; j < 3; j++)
            distance = std::max(distance, WordDistance((s32)Take->Records[wordIndex + j].Param, matrix[12 + j]));
        if (distance > ReadbackBound)
            return;
        for (u32 j = 0; j < 3; j++)
            Take->Records[wordIndex + j].Param = (u32)matrix[12 + j];
    }

    bool Replay(Replayer& shadow, const SceneInfo& current, const SceneInfo& previous)
    {
        shadow.Begin();

        PatchCamera(current, previous);

        if (NumMovingCurrent)
        {
            CaptureBatchClips(shadow, current);
            shadow.Rewind();
        }
        MatchMoving(current, previous);

        s64 halfCameraStep = 0;
        for (u32 i = 9; i < 12; i++)
            halfCameraStep = std::max(halfCameraStep, WordDistance(previous.Top()->Words[i], current.Top()->Words[i]) / 2);
        ReadbackBound = halfCameraStep + MaxReadbackObjectStep;

        u32 nextMoving = 0;
        u32 nextBatchIndex = NumMovingCurrent ? current.Batches[MovingCurrent[0]].Index : UINT32_MAX;
        u32 nextReadback = 0;
        u32 nextReadbackIndex = current.NumReadbackLoads ? current.ReadbackLoads[0].Index : UINT32_MAX;
        // a moving billboard with no partner keeps its placement from B: the halfway camera on it would put an object the
        // camera follows half a step off
        u32 keepReadbackUntil = 0;

        // EXPAND's margins of the in-between scene: the shadow's polygons through EXPAND's submit hook, into lists of their own
        shadow.BeginDraw();

        u32 i = 0;
        while (i < Take->NumRecords)
        {
            u8 command = Take->Records[i].Command;
            u32 numWords = std::max<u32>(NumParams(command), 1);

            if (i == nextBatchIndex)
            {
                if (!PairBatch(nextMoving, current, previous))
                    keepReadbackUntil = current.Batches[MovingCurrent[nextMoving]].EndIndex;
                nextMoving++;
                nextBatchIndex = nextMoving < NumMovingCurrent ? current.Batches[MovingCurrent[nextMoving]].Index : UINT32_MAX;
            }
            if (i == nextReadbackIndex)
            {
                if (i >= keepReadbackUntil)
                    FixReadbackLoad(shadow, i);
                nextReadback++;
                nextReadbackIndex = nextReadback < current.NumReadbackLoads ? current.ReadbackLoads[nextReadback].Index : UINT32_MAX;
            }

            switch (command)
            {
            case 0x50: // the shadow never swaps
            case 0x70: // the box and vector tests: the game already has their results
            case 0x72:
                break;
            case 0x71: // the position test's result is the game's too, but it sets the vertex
                shadow.SetVertex((s16)(Take->Records[i].Param & 0xFFFF), (s16)(Take->Records[i].Param >> 16),
                    (s16)(Take->Records[i + 1].Param & 0xFFFF));
                break;
            default:
                shadow.Run(command, &Take->Records[i], numWords);
                break;
            }
            i += numWords;
        }

        return shadow.EndDraw();
    }
};

} // namespace pk_smooth
