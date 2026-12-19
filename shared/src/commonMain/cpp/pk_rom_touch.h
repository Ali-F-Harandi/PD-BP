// A GBA game's ROM read where it lies, in a build whose ROM may not all be in memory: an Old 3DS in its 64 MB mode keeps
// only the 32 KB pieces something asked for (3ds/ctr/rom_pager.c), so code that reads the ROM through a pointer names the
// bytes it's about to read first. Reading without it still works there, through the CPU's data abort, but the 3DS's own
// kernel crashes when a thread is interrupted in the middle of one (proven 2026-12-16), so that's a net, not a way.
//
// Only a build with PK_ROM_TOUCH has any of this; everywhere else the ROM is plain memory and these are nothing.
#ifndef PK_ROM_TOUCH_H
#define PK_ROM_TOUCH_H

#include <stddef.h>
#include <stdint.h>

#ifdef PK_ROM_TOUCH
// NULL: the whole ROM is in memory. [write]: the bytes are about to be written (a patch), so they stay for good. A pointer
// that isn't into the ROM is left alone.
extern void (*pk_rom_touch_hook)(const void* at, size_t len, int write);
#define pk_rom_touch(at, len) ((void) (pk_rom_touch_hook ? pk_rom_touch_hook((at), (len), 0) : (void) 0))
#define pk_rom_touch_write(at, len) ((void) (pk_rom_touch_hook ? pk_rom_touch_hook((at), (len), 1) : (void) 0))
#define pk_rom_on_demand() (pk_rom_touch_hook != NULL)
#else
#define pk_rom_touch(at, len) ((void) sizeof(at), (void) sizeof(len))
#define pk_rom_touch_write(at, len) ((void) sizeof(at), (void) sizeof(len))
#define pk_rom_on_demand() 0
#endif

// A walk over the whole ROM: at each piece's start, the piece and a little of the next ([ahead]: what a match at the
// piece's end reads on). [i]: the offset the walk is at, its step 1, 2 or 4.
#define PK_ROM_PIECE 0x8000u
#ifdef PK_ROM_TOUCH
#define pk_rom_walk(rom, size, i, ahead) \
    do { \
        if (pk_rom_on_demand() && !((i) & (PK_ROM_PIECE - 1) & ~3u)) { \
            size_t left_ = (size) - (i), want_ = PK_ROM_PIECE + (ahead); \
            pk_rom_touch((rom) + (i), left_ < want_ ? left_ : want_); \
        } \
    } while (0)
#else
#define pk_rom_walk(rom, size, i, ahead) ((void) 0)
#endif

#endif
