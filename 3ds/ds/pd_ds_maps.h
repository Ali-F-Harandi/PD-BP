// The DS spike's big blocks from lent memory (pd_ds_maps.c, shim/sys/mman.h).
#ifndef PD_DS_MAPS_H
#define PD_DS_MAPS_H
#include <stddef.h>
#ifdef __cplusplus
extern "C" {
#endif
// Lend [n] bytes at [p] for the blocks (NULL, 0: take it back; every block cut from it is then gone).
void pd_ds_maps_lend(void* p, size_t n);
// How much of it is cut.
size_t pd_ds_maps_used(void);
#ifdef __cplusplus
}
#endif
#endif
