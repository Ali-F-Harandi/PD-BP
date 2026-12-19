/* melonDS's ARMJIT_Global.h on the Switch, for PokeDaisy's Switch build (docs/plans/switch-port.md; GPL-3.0-or-later,
 * as melonDS). melonDS's own ARMJIT_Global.cpp hands out executable slices of one static block it makes writable with
 * mprotect / VirtualProtect: a Switch homebrew program has neither. There the ARM64 compiler makes its own code memory
 * (ARMJIT_A64/ARMJIT_Compiler.cpp's __SWITCH__ path: a heap buffer turned into code memory and written through a second
 * view), so this hands out nothing. It still registers fast memory's fault handler (libnx's exception handler, set up
 * by switch/melonds/melonds_switch.py's edit of ARMJIT_Memory.cpp). */
#include "ARMJIT_Global.h"
#include "ARMJIT_Memory.h"

#include <mutex>

namespace melonDS
{

namespace ARMJIT_Global
{

static std::mutex globalMutex;
static int RefCounter = 0;

void* AllocateCodeMem()
{
    return nullptr; // the compiler maps its own on the Switch
}

void FreeCodeMem(void* codeMem)
{
    (void)codeMem;
}

void Init()
{
    std::lock_guard guard(globalMutex);
    if (++RefCounter == 1)
        ARMJIT_Memory::RegisterFaultHandler();
}

void DeInit()
{
    std::lock_guard guard(globalMutex);
    if (--RefCounter == 0)
        ARMJIT_Memory::UnregisterFaultHandler();
}

}

}
