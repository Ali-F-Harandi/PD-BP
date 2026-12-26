/* Code memory and thread placement for DSperate on the Switch (code_memory.h). The memory is made the way melonDS's
 * ARM64 recompiler makes its own there: a block of the heap lent to the process as code (read and run), then mapped a
 * second time to write to it. */
#include "code_memory.h"

#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <switch.h>

namespace pd_switch {

Code code;

static void *heap;      // the block lent: not readable while it is
static VirtmemReservation *reserved; // the writing address, kept from libnx's other mappings

uint8_t *code_open(size_t size) {
  const char *step = "finding room for the code memory";
  Result rc = 0;
  const Handle self = envGetOwnProcessHandle();
  if (self == INVALID_HANDLE) {
    fprintf(stderr, "[dsperate] no code memory: the loader gave no process handle\n");
    return nullptr;
  }
  heap = aligned_alloc(0x1000, size);
  if (!heap) {
    fprintf(stderr, "[dsperate] no code memory: %zu MB of memory aren't free\n", size >> 20);
    return nullptr;
  }
  memset(heap, 0, size);
  virtmemLock();
  // libnx's own search, as melonDS's fast memory uses on consoles. Not a place counted from __start__: that symbol was 0
  // in a core linked into the host.
  uint8_t *rx = static_cast<uint8_t *>(virtmemFindCodeMemory(size, 0x1000));
  void *rw = virtmemFindAslr(size, 0x1000);
  bool lent = false, mapped = false;
  if (rx && rw) {
    step = "svcMapProcessCodeMemory";
    rc = svcMapProcessCodeMemory(self, (u64)rx, (u64)heap, size);
    lent = R_SUCCEEDED(rc);
    if (lent) {
      step = "svcSetProcessMemoryPermission";
      rc = svcSetProcessMemoryPermission(self, (u64)rx, size, Perm_Rx);
    }
    if (lent && R_SUCCEEDED(rc)) {
      step = "svcMapProcessMemory";
      rc = svcMapProcessMemory(rw, self, (u64)rx, size);
      mapped = R_SUCCEEDED(rc);
    }
    if (mapped)
      reserved = virtmemAddReservation(rw, size);
  }
  virtmemUnlock();
  if (!mapped) {
    fprintf(stderr, "[dsperate] no code memory: %s failed (0x%x)\n", step, (unsigned)rc);
    // Lent memory that won't come back can't go to the heap again.
    if (!lent || R_SUCCEEDED(svcUnmapProcessCodeMemory(self, (u64)rx, (u64)heap, size)))
      free(heap);
    heap = nullptr;
    return nullptr;
  }
  code.base = rx;
  code.size = size;
  code.delta = static_cast<uint8_t *>(rw) - rx;
  fprintf(stderr, "[dsperate] code memory: %zu MB at %p, written through %p\n", size >> 20, (void *)rx, rw);
  return rx;
}

void code_close() {
  if (!code.base)
    return;
  const Handle self = envGetOwnProcessHandle();
  virtmemLock();
  Result rc = svcUnmapProcessMemory(code.base + code.delta, self, (u64)code.base, code.size);
  if (reserved)
    virtmemRemoveReservation(reserved);
  reserved = nullptr;
  if (R_SUCCEEDED(rc))
    rc = svcUnmapProcessCodeMemory(self, (u64)code.base, (u64)heap, code.size);
  virtmemUnlock();
  if (R_SUCCEEDED(rc))
    free(heap);
  else
    fprintf(stderr, "[dsperate] the code memory wasn't given back (0x%x)\n", (unsigned)rc);
  heap = nullptr;
  code = Code();
}

void place_thread(int index) {
  const char *env = getenv("POCKET_SWITCH_CORES"); // 0 = everything on core 0, to compare (linux/switch_host.c)
  if (env && !strcmp(env, "0"))
    return;
  const int core = index % 2 ? 0 : 2;
  const Result rc = svcSetThreadCoreMask(CUR_THREAD_HANDLE, core, 1u << core);
  if (R_FAILED(rc))
    fprintf(stderr, "[dsperate] a drawing thread stays on core %d (0x%x)\n", (int)svcGetCurrentProcessorNumber(),
            (unsigned)rc);
}

} // namespace pd_switch
