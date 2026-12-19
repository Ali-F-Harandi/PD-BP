// The game's ROM loaded on demand, for an Old 3DS in its normal 64 MB mode (rom_pager.c). There the app's memory can't
// hold a 32 MB game whole, and asking for the 80 MB mode reboots the console's system on every launch (23 s from HOME, 9 s
// in the 64 MB mode, 2026-12-14). The game's 32 MB stays at one address, but only the 32 KB pieces something asked for are
// real memory, read from the SD card as they're asked for: gpSP asks as its own map of the cartridge misses
// (pager_core_page), everything else before it reads (pk_rom_touch.h). The oldest piece goes when the budget is spent; one
// something wrote to (a patch, a cheat) stays for good.
//
// A read nobody asked for is caught as a data abort (each thread's exception handler) and served too, but that must stay
// rare: the 3DS's kernel crashes when a higher-priority thread interrupts one while it's being handed over (proven
// 2026-12-16 with `pagerstress`: within 5,000 of them; 120,000 pieces asked for by plain calls were fine).
#ifndef PD_ROM_PAGER_H
#define PD_ROM_PAGER_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#define PAGER_WINDOW_SIZE (32u << 20)

// From __system_allocateHeaps, before anything else: the memory left uncommitted for the pieces (0 = no pager: a New 3DS,
// the 80 MB mode).
void pager_setup(uint32_t pool);
bool pager_active(void);
size_t pager_pool(void);
uint8_t* pager_window(void);

// Every thread that may touch the game: the main thread calls it itself, the others get it from host.c's thread wrapper.
void pager_thread_init(void);

// The window backed by sdmc:path, read on demand (size: the file's). False: the file didn't open.
bool pager_open(const char* path, uint32_t size);
// Why the last pager_open didn't: the system's result code (0xFFFFFFFF = a name it couldn't be given).
uint32_t pager_open_error(void);
// The window's first size bytes as real memory now, for a core that reads the whole game in itself (size <= the budget).
uint8_t* pager_commit(uint32_t size);
// Everything given back, the file closed.
void pager_close(void);

// Bytes of the window about to be read (or written): in memory once this returns. pk_rom_touch.h's hook while a game is
// open on demand; any other pointer is left alone.
void pager_touch(const void* at, size_t len, int write);
// gpSP's map of the cartridge: piece idx about to be in it (on), or out of it again. In it, a piece stays. At most
// pager_core_pages() at once, which leaves the rest of the app its share.
void pager_core_page(uint32_t idx, int on);
uint32_t pager_core_pages(void);

// A pass over the game (a first start's, host/pd_rom_scan.c) about to read [len] bytes at [at] next: a thread brings them in
// while the pass goes on. Called as it moves; no length = the pass is over. Nothing when the game isn't read on demand.
void pager_ahead(const void* at, size_t len);

#define PAGER_FAULTS_KEPT 12
struct pager_fault {
    uintptr_t pc, lr;
    uint32_t offset;
};
struct pager_stats {
    uint32_t faults, reads, evictions, pinned, resident, budget; // faults: reads nobody asked for, the first ones in [at]
    uint64_t readUs;
    struct pager_fault at[PAGER_FAULTS_KEPT];
};
void pager_get_stats(struct pager_stats* out);

#endif

#ifdef PD_DEV
void pager_cap(uint32_t bytes);
// The dev link's `pagerstress`: count pieces a thread brought in through faults or plain calls (rom_pager.c).
uint32_t pager_stress(bool faults, uint32_t with, uint32_t count, uint32_t* done);
#endif
