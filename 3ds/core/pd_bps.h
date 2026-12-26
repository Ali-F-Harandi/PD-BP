// BPS ROM patches (Library > TOOLS > PATCH A ROM): applies a .bps patch to a copy of a ROM.
#ifndef PD_BPS_H
#define PD_BPS_H

#include <stddef.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>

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

// The same patch a slice at a time, for a console that can hold neither ROM in memory (a 3DS, a Vita): the patch read in
// steps, the ROM it's for through [read] (any offset), the result written to a file as it's made. Every check
// pd_bps_apply_buffer makes, in the same order, the patch's own CRC first. The source's size and CRC are the caller's to
// match (pd_bps_header gives them) before the stream is opened.
typedef long (*pd_bps_read_fn)(void* ctx, long offset, void* buf, long len);

// What a patch says before it's applied: the size and CRC32 of the ROM it's for. false: not a BPS file (or unreadable).
bool pd_bps_header(const char* patchPath, uint64_t* sourceSize, uint32_t* sourceCrc);

struct pd_bps_stream {
    FILE *patch, *out;
    pd_bps_read_fn read;
    void* ctx;
    int stage;                       // checking the patch, applying, done
    long patchLen, end, at;          // the patch's length, where its actions end, the next byte to read
    long pbufAt, pbufLen, sbufAt, sbufLen, tbufAt, tbufLen, wbufLen, flushed;
    uint64_t sourceSize, targetSize, out_, left;
    int64_t sourceRel, targetRel;
    int kind;                        // the action in progress (left bytes of it), -1 none
    uint32_t crc, sourceCrc, targetCrc;
    char path[512];
    uint8_t pbuf[16384], sbuf[16384], tbuf[16384], wbuf[32768];
};

// Opens [patchPath] and creates [outPath] for the result. false with a player-readable [err].
bool pd_bps_stream_open(struct pd_bps_stream* st, const char* patchPath, pd_bps_read_fn read, void* ctx, const char* outPath,
                        char* err, size_t errLen);
// About [budget] bytes of work: 0 = more to do, 1 = the result is written and checked, -1 = failed ([err]).
int pd_bps_stream_step(struct pd_bps_stream* st, long budget, char* err, size_t errLen);
// How far it is, 0-100.
int pd_bps_stream_percent(const struct pd_bps_stream* st);
// Closes the files; a result that isn't kept is deleted.
void pd_bps_stream_close(struct pd_bps_stream* st, bool keep);
// Where the patched copy goes: [dir]/<the patch's name><the ROM's extension>, " (2)" ... when that's taken.
void pd_bps_out_name(const char* romFile, const char* patchFile, const char* dir, char* out, size_t outLen);

#endif