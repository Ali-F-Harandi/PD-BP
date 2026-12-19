// BPS ROM patches (Library > TOOLS > PATCH A ROM): applies a .bps patch to a copy of a ROM.
#ifndef PD_BPS_H
#define PD_BPS_H

#include <stddef.h>
#include <stdbool.h>
#include <stdint.h>

// [patch] applied to [rom] in memory, by byuu's BPS spec (the app's BpsPatch): the patch's own CRC first, then the
// source's size and CRC, every action bounds-checked, the result's size and CRC last. The result (malloc'd, [outLen]
// bytes), or NULL with a player-readable [err].
uint8_t* pd_bps_apply_buffer(const uint8_t* rom, size_t romLen, const uint8_t* patch, size_t patchLen, size_t* outLen,
                             char* err, size_t errLen);

// Reads [romPath] and [patchPath], verifies the patch's three CRCs and writes the result into [outDir] named after the
// patch ("<patch>.gba" for a .gba ROM), or beside the ROM as "<name>.patched<ext>" when [outDir] is NULL or empty.
// [outPath] receives the written name. false, with a player-readable [err], when the patch or a file isn't usable.
bool pd_bps_apply_to(const char* romPath, const char* patchPath, const char* outDir, char* outPath, size_t outLen,
                     char* err, size_t errLen);

// The old form: the patched copy beside the ROM.
bool pd_bps_apply(const char* romPath, const char* patchPath, char* outPath, size_t outLen, char* err, size_t errLen);

#endif