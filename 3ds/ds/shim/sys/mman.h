// The 3DS has no mmap: DSperate maps only anonymous zeroed memory once the cart is streamed (dsperate_3ds.h), so that is
// all this gives - a zeroed, page-aligned block, from memory lent for the run (pd_ds_maps_lend: the GBA's ROM buffer, unused
// while no GBA game runs) where it fits, else from the heap. A file mapping fails (the cart goes through
// RomSource::stream_file instead, pd_ds_rom_stream.inc).
#pragma once
#include <errno.h>
#include <stdlib.h>
#include <string.h>
#include <sys/types.h>

#define PROT_NONE 0
#define PROT_READ 1
#define PROT_WRITE 2
#define PROT_EXEC 4
#define MAP_SHARED 0x01
#define MAP_PRIVATE 0x02
#define MAP_FIXED 0x10
#define MAP_ANONYMOUS 0x20
#define MAP_ANON MAP_ANONYMOUS
#define MAP_NORESERVE 0x4000
#define MAP_FAILED ((void*) -1)
#define MADV_DONTNEED 4
#define MADV_WILLNEED 3

#ifdef __cplusplus
extern "C" {
#endif
// ds/pd_ds_maps.c: a block of the lent memory (zeroed), NULL when it doesn't fit; whether [p] came from it.
void* pd_ds_maps_take(size_t len);
int pd_ds_maps_owns(const void* p);
#ifdef __cplusplus
}
#endif

static inline void* mmap(void* addr, size_t len, int prot, int flags, int fd, off_t off) {
    (void) addr; (void) prot; (void) off;
    if (!(flags & MAP_ANONYMOUS) || fd != -1 || (flags & MAP_FIXED)) {
        errno = ENODEV;
        return MAP_FAILED;
    }
    size_t n = (len + 0xFFF) & ~(size_t) 0xFFF;
    void* p = pd_ds_maps_take(n);
    if (p) return p;
    p = aligned_alloc(0x1000, n);
    if (!p) {
        errno = ENOMEM;
        return MAP_FAILED;
    }
    memset(p, 0, n);
    return p;
}

static inline int munmap(void* p, size_t len) {
    (void) len;
    if (!pd_ds_maps_owns(p)) free(p);
    return 0;
}

static inline int madvise(void* p, size_t len, int advice) { (void) p; (void) len; (void) advice; return 0; }
static inline int mprotect(void* p, size_t len, int prot) { (void) p; (void) len; (void) prot; return 0; }
