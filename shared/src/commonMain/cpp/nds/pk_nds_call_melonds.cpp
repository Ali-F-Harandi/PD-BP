// melonDS memory adapter for the shared DS field jobs.
#include <atomic>
#include "pk_nds_call_memory.h"
#include "NDS.h"
#ifdef PK_NDS_MULTI_CORE
#include "pk_nds_cores.h"
#endif

using namespace melonDS;

static PkNdsCallMemory callMemory(NDS* nds)
{
    return {
        nds,
        [](void* ctx, u32 addr) {
            auto* n = static_cast<NDS*>(ctx);
            u32 value = 0;
            for (int i = 0; i < 4; ++i)
                value |= (u32)n->MainRAM[(addr + i) & n->MainRAMMask] << (8 * i);
            return value;
        },
        [](void* ctx, u32 addr, u32 value) {
            auto* n = static_cast<NDS*>(ctx);
            for (int i = 0; i < 4; ++i)
                n->MainRAM[(addr + i) & n->MainRAMMask] = (u8)(value >> (8 * i));
        },
        [](void* ctx, u32 addr, void* dst, u32 len) {
            auto* n = static_cast<NDS*>(ctx);
            auto* bytes = static_cast<u8*>(dst);
            for (u32 i = 0; i < len; ++i)
                bytes[i] = n->ARM9.ITCM[(addr + i) & (ITCMPhysicalSize - 1)];
        },
        [](void* ctx, u32 addr, const void* src, u32 len) {
            auto* n = static_cast<NDS*>(ctx);
            const auto* bytes = static_cast<const u8*>(src);
            for (u32 i = 0; i < len; ++i)
                n->ARM9.ITCM[(addr + i) & (ITCMPhysicalSize - 1)] = bytes[i];
#ifdef JIT_ENABLED
            for (u32 a = addr & ~3u; a < addr + len; a += 4)
                n->JIT.CheckAndInvalidate<0, ARMJIT_Memory::memregion_ITCM>(a);
#endif
        }
    };
}

int pk_nds_call_action(NDS* nds, const PkNdsFieldGame* game, int action, const u32 args[4])
{
    return nds ? pk_nds_call_action(callMemory(nds), game, action, args) : 0;
}

int pk_nds_call_ops(NDS* nds, const PkNdsFieldGame* game, const PkNdsOp* ops, int n)
{
    return nds ? pk_nds_call_ops(callMemory(nds), game, ops, n) : 0;
}

int pk_nds_call_script(NDS* nds, const PkNdsFieldGame* game, const u8* bytes, u32 len)
{
    return nds ? pk_nds_call_script(callMemory(nds), game, bytes, len) : 0;
}

void pk_nds_call_itcm_write(NDS* nds, u32 addr, const void* src, u32 len)
{
    if (nds) pk_nds_call_itcm_write(callMemory(nds), addr, src, len);
}

void pk_nds_call_frame(NDS* nds, const PkNdsFieldGame* game)
{
    if (nds) pk_nds_call_frame(callMemory(nds), game);
}

// The HMs the bag holds (DsHmFree.ownedMask, bit i = the game's i-th HM), for Gen 5's NO HMS NEEDED; all until told.
static std::atomic<uint32_t> hmOwned {0xFFFFFFFFu};

extern "C" void pk_nds_set_hm_owned(uint32_t mask)
{
    hmOwned.store(mask);
#ifdef PK_NDS_MULTI_CORE
    pk_ndsb_set_hm_owned(mask);   // BananaDS's library keeps its own (DSperate's glue reads this one: pk_nds_hm_owned)
#endif
}

extern "C" uint32_t pk_nds_hm_owned(void) { return hmOwned.load(); }

void pk_nds_call_hm_free_frame(NDS* nds, const PkNdsFieldGame* game, bool on)
{
    if (!nds) return;
    uint32_t changed[8];
    const int n = pk_nds_call_hm_free(callMemory(nds), game, on, hmOwned.load(), changed);
#ifdef JIT_ENABLED
    // the JIT's compiled copies of the code the hooks changed go with it
    for (int i = 0; i < n; i++) nds->JIT.CheckAndInvalidate<0, ARMJIT_Memory::memregion_MainRAM>(changed[i]);
#else
    (void)n;
#endif
}

void pk_nds_call_cancel(NDS* nds, const PkNdsFieldGame* game)
{
    if (nds) pk_nds_call_cancel(callMemory(nds), game);
    else pk_nds_call_reset();
}

bool pk_nds_call_disarm_loaded(NDS* nds, const PkNdsFieldGame* game)
{
    return nds ? pk_nds_call_disarm_loaded(callMemory(nds), game) : false;
}
