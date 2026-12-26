// PATCH A ROM in the library's SETTINGS (the app's RomPatchFlow, the desktop's TOOLS > PATCH A ROM): a .bps from the ROMs
// folder, the game it's for found among the library's by the size and CRC32 the patch names, the patched game written
// beside them under the patch's name and picked on the GAMES page. All of it a slice a frame, through the host's
// read_rom and small buffers (pd_bps_stream): a 32 MB hack fits an Old 3DS, which can't hold it in memory twice.
#if !defined(_WIN32) && !defined(_POSIX_C_SOURCE)
#define _POSIX_C_SOURCE 200809L // strdup, under -std=c11 with glibc
#endif
#include "pd_library_internal.h"

#include "pd_bps.h"
#include "pd_tr.h"

#include <dirent.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>

enum { P_IDLE, P_FIND, P_CRC, P_APPLY };

#define SLICE (256 * 1024) // bytes a frame: about 10 ms of an Old 3DS's SD card

static bool bps_name(const char* name) {
    size_t n = strlen(name);
    return n > 4 && !strcasecmp(name + n - 4, ".bps") && name[0] != '.';
}

static int cmp_name(const void* a, const void* b) { return strcasecmp((const char*) a, (const char*) b); }

void lib_patch_scan(struct pd_library* l) {
    l->patchCount = 0;
    if (!l->host || !l->host->patchDir || lib_patch_busy(l)) return;
    DIR* d = opendir(l->host->patchDir);
    if (!d) return;
    struct dirent* e;
    while ((e = readdir(d)) && l->patchCount < (int) (sizeof l->patchNames / sizeof l->patchNames[0]))
        if (bps_name(e->d_name) && strlen(e->d_name) < sizeof l->patchNames[0])
            snprintf(l->patchNames[l->patchCount++], sizeof l->patchNames[0], "%s", e->d_name);
    closedir(d);
    qsort(l->patchNames, (size_t) l->patchCount, sizeof l->patchNames[0], cmp_name);
}

bool lib_patch_busy(const struct pd_library* l) { return l->patchStage != P_IDLE; }

const char* lib_patch_value(const struct pd_library* l) {
    static char text[48];
    switch (l->patchStage) {
    case P_FIND:
    case P_CRC: return "LOOKING…";
    case P_APPLY:
        snprintf(text, sizeof text, pd_tr("PATCHING %d%%"), l->patchStream ? pd_bps_stream_percent(l->patchStream) : 0);
        return text;
    default: break;
    }
    if (l->patchStatus) return l->patchStatus;
    if (!l->patchCount) return "NONE";
    return "";
}

static void patch_path(const struct pd_library* l, const char* name, char* out, size_t len) {
    snprintf(out, len, "%s/%s", l->host->patchDir, name);
}

static void end(struct pd_library* l, const char* status) {
    if (l->patchStream) {
        pd_bps_stream_close(l->patchStream, false);
        free(l->patchStream);
        l->patchStream = NULL;
    }
    l->patchStage = P_IDLE;
    l->patchStatus = status;
    l->dirty = true;
}

void lib_patch_start(struct pd_library* l, int which) {
    if (lib_patch_busy(l) || which < 0 || which >= l->patchCount || !l->host || !l->host->read_rom) return;
    char path[600];
    patch_path(l, l->patchNames[which], path, sizeof path);
    uint64_t size;
    uint32_t crc;
    l->patchStatus = NULL;
    if (!pd_bps_header(path, &size, &crc)) {
        end(l, "DAMAGED PATCH");
        return;
    }
    snprintf(l->patchOut, sizeof l->patchOut, "%s", l->patchNames[which]); // the patch's name, until the game's is known
    l->patchSize = size;
    l->patchWant = crc;
    l->patchCandidate = 0;
    l->patchBase = -1;
    l->patchStage = P_FIND;
    l->dirty = true;
}

// The patch being applied: its name kept in patchOut until the output's name takes its place.
static char patchFile[96];

static long base_read(void* ctx, long offset, void* buf, long len) {
    struct pd_library* l = ctx;
    return l->host->read_rom(l->host->ctx, l->games[l->patchBase].file, offset, buf, len);
}

static void apply_start(struct pd_library* l) {
    const struct pd_library_game* base = &l->games[l->patchBase];
    char patch[600], dir[600], out[600];
    snprintf(patchFile, sizeof patchFile, "%.95s", l->patchOut);
    patch_path(l, patchFile, patch, sizeof patch);
    snprintf(dir, sizeof dir, "%s", l->host->patchDir);
    pd_bps_out_name(base->file, patchFile, dir, out, sizeof out);
    const char* slash = strrchr(out, '/');
    snprintf(l->patchOut, sizeof l->patchOut, "%.111s", slash ? slash + 1 : out);
    l->patchStream = malloc(sizeof *l->patchStream);
    char err[96];
    if (!l->patchStream || !pd_bps_stream_open(l->patchStream, patch, base_read, l, out, err, sizeof err)) {
        free(l->patchStream);
        l->patchStream = NULL;
        end(l, "NOT SAVED");
        return;
    }
    l->patchStage = P_APPLY;
}

// The finished game into the list, picked on the GAMES page.
static void added(struct pd_library* l) {
    if (l->count < PD_LIBRARY_MAX) {
        char* file = strdup(l->patchOut);
        if (file) {
            memset(&l->games[l->count], 0, sizeof l->games[0]);
            l->games[l->count++].file = file;
            pd_library_refresh(l);
            pd_library_select(l, file);
        }
    }
}

void lib_patch_tick(struct pd_library* l) {
    const struct pd_library_host* h = l->host;
    if (l->patchStage == P_FIND) {
        // A game that is exactly the patch's size: a byte at its last place and none past it (a few reads, not a hash).
        for (; l->patchCandidate < l->count; l->patchCandidate++) {
            const struct pd_library_game* g = &l->games[l->patchCandidate];
            if (g->console == PD_CONSOLE_DS || !l->patchSize) continue;
            if (g->size && (unsigned long long) g->size != l->patchSize) continue;
            uint8_t b;
            long last = (long) l->patchSize - 1;
            if (h->read_rom(h->ctx, g->file, last, &b, 1) != 1 || h->read_rom(h->ctx, g->file, last + 1, &b, 1) > 0) continue;
            l->patchBase = l->patchCandidate++;
            l->patchAt = 0;
            l->patchCrc = 0xFFFFFFFFu;
            l->patchStage = P_CRC;
            return;
        }
        end(l, "NO ROM FITS");
        return;
    }
    if (l->patchStage == P_CRC) {
        static uint8_t buf[32 * 1024];
        static uint32_t table[256];
        if (!table[1])
            for (uint32_t i = 0; i < 256; i++) {
                uint32_t c = i;
                for (int k = 0; k < 8; k++) c = (c >> 1) ^ (0xEDB88320u & (0u - (c & 1u)));
                table[i] = c;
            }
        for (long done = 0; done < SLICE && (unsigned long long) l->patchAt < l->patchSize; ) {
            long want = (long) sizeof buf;
            if ((unsigned long long) (l->patchAt + want) > l->patchSize) want = (long) (l->patchSize - (unsigned long long) l->patchAt);
            long got = h->read_rom(h->ctx, l->games[l->patchBase].file, l->patchAt, buf, want);
            if (got != want) {
                l->patchStage = P_FIND; // unreadable: the next one
                return;
            }
            for (long i = 0; i < got; i++) l->patchCrc = table[(l->patchCrc ^ buf[i]) & 0xFF] ^ (l->patchCrc >> 8);
            l->patchAt += got;
            done += got;
        }
        if ((unsigned long long) l->patchAt < l->patchSize) return;
        if (~l->patchCrc == l->patchWant) apply_start(l);
        else l->patchStage = P_FIND;
        l->dirty = true;
        return;
    }
    if (l->patchStage == P_APPLY) {
        char err[96];
        int was = pd_bps_stream_percent(l->patchStream);
        int r = pd_bps_stream_step(l->patchStream, SLICE, err, sizeof err);
        if (pd_bps_stream_percent(l->patchStream) != was) l->dirty = true;
        if (r == 0) return;
        if (r < 0) {
            end(l, strstr(err, "Couldn't") ? "NOT SAVED" : "DAMAGED PATCH");
            return;
        }
        pd_bps_stream_close(l->patchStream, true);
        free(l->patchStream);
        l->patchStream = NULL;
        l->patchStage = P_IDLE;
        l->patchStatus = "DONE";
        added(l);
        lib_patch_scan(l);
        l->dirty = true;
    }
}

// --- SETTINGS FILE: EXPORT, then the files to IMPORT, all done by the host (linux/settings_file.c with its own list). ---

void lib_sf_scan(struct pd_library* l) {
    l->sfCount = l->host && l->host->settings_files ? l->host->settings_files(l->host->ctx, l->sfNames, l->sfLabels, 8) : 0;
    if (l->sfCount < 0) l->sfCount = 0;
}

int lib_sf_choices(const struct pd_library* l) {
    return l->host && l->host->settings_export ? 1 + l->sfCount : 0;
}

const char* lib_sf_choice(const struct pd_library* l, int choice) {
    if (choice == 0) return "EXPORT";
    return choice > 0 && choice <= l->sfCount ? l->sfLabels[choice - 1] : "";
}

bool lib_sf_pick(struct pd_library* l, int choice) {
    if (!l->host || !l->host->settings_export) return false;
    if (choice == 0) {
        l->sfStatus = l->host->settings_export(l->host->ctx) ? "SAVED" : "NOT SAVED";
        lib_sf_scan(l);
        return false;
    }
    if (choice < 1 || choice > l->sfCount) return false;
    bool done = l->host->settings_import(l->host->ctx, l->sfNames[choice - 1]);
    l->sfStatus = done ? "DONE" : "NOT A SETTINGS FILE";
    lib_sf_scan(l);
    return done;
}
