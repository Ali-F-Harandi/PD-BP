/* WILD ENCOUNTERS' switch in a ROM (wild.c). GPL-3.0. */
#ifndef POCKET_WILD_H
#define POCKET_WILD_H
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
/* sWildEncountersDisabled's EWRAM address in rom (its bytes, size long), or 0 when its code isn't a known shape. */
uint32_t pk_wild_switch_find(const uint8_t *rom, size_t size);

/* The same search a stretch of the ROM at a time, beside others over the same bytes (3ds/host/pd_rom_scan.c): the
 * stretches in order, from 0 to the ROM's end, each in memory with PK_WILD_AHEAD bytes past it (a literal pool's word sits
 * up to 1 KB past its `ldr`). */
#define PK_WILD_AHEAD 0x460
struct pk_wild_search {
    bool bpre, cfru, gccMany;
    uint32_t found, gcc;
};
void pk_wild_search_begin(struct pk_wild_search *s, const uint8_t *rom, size_t size);
void pk_wild_search_step(struct pk_wild_search *s, const uint8_t *rom, size_t size, size_t from, size_t to);
uint32_t pk_wild_search_end(const struct pk_wild_search *s);
#endif
