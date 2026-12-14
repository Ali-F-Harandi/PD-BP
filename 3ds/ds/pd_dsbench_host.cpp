// pd_dsbench_host: the DS spike's bench on a desktop (pd_dsbench.h).
//   pd_dsbench_host --rom R [--save S] [--state-in F] [--state-out F] [--keys K] [--frames N] [--warmup N]
//                   [--hash-every N] [--cores N] [--slots N] [--profile] [--shot PREFIX] [--report FILE]
#include <cstdio>
#include <cstdlib>
#include <cstring>

#include "pd_dsbench.h"

int main(int argc, char** argv) {
    struct pd_dsbench_args a = {};
    a.frames = 600;
    a.cores = 1;
    a.romSlots = 256;
    for (int i = 1; i < argc; i++) {
        const char* k = argv[i];
        const char* v = i + 1 < argc ? argv[i + 1] : nullptr;
        if (!strcmp(k, "--profile")) { a.profile = 1; continue; }
        if (!v) { fprintf(stderr, "%s needs a value\n", k); return 2; }
        i++;
        if (!strcmp(k, "--rom")) a.rom = v;
        else if (!strcmp(k, "--save")) a.save = v;
        else if (!strcmp(k, "--state-in")) a.stateIn = v;
        else if (!strcmp(k, "--state-out")) a.stateOut = v;
        else if (!strcmp(k, "--keys")) a.keys = v;
        else if (!strcmp(k, "--frames")) a.frames = atoi(v);
        else if (!strcmp(k, "--warmup")) a.warmup = atoi(v);
        else if (!strcmp(k, "--hash-every")) a.hashEvery = atoi(v);
        else if (!strcmp(k, "--cores")) a.cores = atoi(v);
        else if (!strcmp(k, "--slots")) a.romSlots = atoi(v);
        else if (!strcmp(k, "--shot")) a.shot = v;
        else if (!strcmp(k, "--report")) a.report = v;
        else { fprintf(stderr, "unknown option %s\n", k); return 2; }
    }
    if (!a.rom) { fprintf(stderr, "--rom is needed\n"); return 2; }
    return pd_dsbench_run(&a);
}
