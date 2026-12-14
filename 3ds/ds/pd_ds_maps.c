// The DS spike's big blocks (shim/sys/mman.h): DSperate maps a few large tables (each CPU's page table is 8 MB on a
// 32-bit host), more than the dev build's heap has beside the library. The dev build lends it the GBA's ROM buffer for a
// run (no GBA game runs then); blocks of 256 KB and up are cut from it in turn and never given back one by one: the
// whole buffer goes back with pd_ds_maps_lend(NULL, 0) once the core is gone. Built on the desktop too (the bench), where
// nothing is lent and every block is the heap's.
#include <stddef.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

#define MAPS_MIN (256u << 10)

static uint8_t* base;
static size_t size, used;

void pd_ds_maps_lend(void* p, size_t n) {
    base = p;
    size = p ? n : 0;
    used = 0;
}

size_t pd_ds_maps_used(void) { return used; }

void* pd_ds_maps_take(size_t len) {
    if (!base || len < MAPS_MIN) return NULL;
    size_t at = (used + 0xFFF) & ~(size_t) 0xFFF;
    if (at > size || len > size - at) return NULL;
    used = at + len;
    memset(base + at, 0, len);
    return base + at;
}

int pd_ds_maps_owns(const void* p) {
    return base && (const uint8_t*) p >= base && (const uint8_t*) p < base + size;
}

// DSperate's page-aligned buffers (mem/page_table.h's alloc_page_buf, rewritten by dsperate.cmake): main RAM, VRAM...
void* pd_ds_page_alloc(size_t align, size_t bytes) {
    size_t n = (bytes + align - 1) & ~(align - 1);
    void* p = pd_ds_maps_take(n);
    return p ? p : aligned_alloc(align, n);
}

void pd_ds_page_free(void* p) {
    if (p && !pd_ds_maps_owns(p)) free(p);
}
