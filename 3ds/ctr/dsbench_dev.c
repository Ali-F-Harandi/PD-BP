// The DS spike's benchmark in the dev build (docs/plans/3ds-ds-games.md, A0): `pdlink dsbench` sends
// FRAMES|WARMUP|CORES|SLOTS|PROFILE|HASH_EVERY|ROM|SAVE|STATE|KEYS ('|' between, an empty field for none; a path without
// "sdmc:" is in the dev folder). It runs from the library, the app held meanwhile (the link too: nothing answers until it
// ends); the report goes to
// sdmc:/pokedaisy-dev/dsbench.txt (appended), the last frame to dsbench.ppm. Never in a player's build.
#if defined(PD_DEV) && defined(PD_DS_SPIKE)

#include "dsbench_dev.h"

#include <3ds.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../ds/pd_ds_maps.h"
#include "../ds/pd_dsbench.h"
#include "devlink.h"
#include "host.h"

#define DEV_DIR "sdmc:/pokedaisy-dev/"

static void dev_file(const char* field, char* out, size_t len) {
    if (!*field) out[0] = 0;
    else if (!strncmp(field, "sdmc:", 5)) snprintf(out, len, "%s", field);
    else snprintf(out, len, DEV_DIR "%s", field);
}

static void progress(void* ctx, int frame, int total, double ms) {
    (void) ctx;
    host_log("dsbench: frame %d of %d, last %.1f ms, heap %lu KiB free", frame, total, ms,
             (unsigned long) host_heap_free() >> 10);
}

#include <malloc.h>

static void memory(void* ctx, char* out, int len) {
    (void) ctx;
    struct mallinfo mi = mallinfo();
    snprintf(out, (size_t) len, "heap %lu KiB free, %lu KiB in use; lent %lu of %lu KiB", (unsigned long) host_heap_free() >> 10,
             (unsigned long) mi.uordblks >> 10, (unsigned long) pd_ds_maps_used() >> 10, (unsigned long) host_rom_arena_size() >> 10);
}

void dsbench_dev_run(const char* line) {
    char copy[1024];
    snprintf(copy, sizeof copy, "%s", line);
    const char* fields[10] = { 0 };
    int n = 0;
    char* at = copy;
    while (n < 10) {
        fields[n++] = at;
        char* bar = strchr(at, '|');
        if (!bar) break;
        *bar = 0;
        at = bar + 1;
    }
    if (n < 7) {
        host_log("dsbench: %d fields, needs FRAMES|WARMUP|CORES|SLOTS|PROFILE|HASH_EVERY|ROM[|SAVE|STATE|KEYS]", n);
        return;
    }
    static char rom[300], save[300], state[300], keys[300];
    dev_file(fields[6], rom, sizeof rom);
    dev_file(n > 7 ? fields[7] : "", save, sizeof save);
    dev_file(n > 8 ? fields[8] : "", state, sizeof state);
    dev_file(n > 9 ? fields[9] : "", keys, sizeof keys);
    struct pd_dsbench_args a = { 0 };
    a.rom = rom;
    a.save = save[0] ? save : NULL;
    a.stateIn = state[0] ? state : NULL;
    a.keys = keys[0] ? keys : NULL;
    a.report = DEV_DIR "dsbench.txt";
    a.shot = DEV_DIR "dsbench";
    a.frames = atoi(fields[0]);
    a.warmup = atoi(fields[1]);
    a.cores = atoi(fields[2]);
    a.romSlots = atoi(fields[3]);
    a.profile = atoi(fields[4]);
    a.hashEvery = atoi(fields[5]);
    a.progress = progress;
    a.memory = memory;
    devlink_bench_cancel = 0;
    a.cancel = &devlink_bench_cancel;
    host_log("dsbench: %s (heap %lu KiB free)", rom, (unsigned long) host_heap_free() >> 10);
    // The GBA's ROM buffer for DSperate's big tables (no GBA game runs from the library); taken back after.
    size_t lent = host_rom_arena_size();
    pd_ds_maps_lend(lent ? host_rom_arena(lent) : NULL, lent);
    int rc = pd_dsbench_run(&a);
    pd_ds_maps_lend(NULL, 0);
    if (devlink_bench_cancel) devlink_take_leave(); // the `leave` was for the bench, not for a game later
    host_log("dsbench: done (%d), heap %lu KiB free", rc, (unsigned long) host_heap_free() >> 10);
}

#endif
