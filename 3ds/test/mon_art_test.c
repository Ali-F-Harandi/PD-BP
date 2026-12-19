// make test-mon-art [ROM_DIR=<dir>]: FOLLOWER's sprites (pd_mon_art.c) read from the hacks the app's PlayerLookTest reads
// them from: each keeps at least as many species as the app's MonArt does, from its own source only, and PIKACHU's frames
// and palette load back. A ROM that isn't there is skipped; retail Emerald is no source.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

#include "../core/pd_mon_art.h"

static int bad, checked;

static uint8_t* load(const char* dir, const char* file, size_t* size) {
    char p[1024];
    snprintf(p, sizeof p, "%s/%s", dir, file);
    FILE* f = fopen(p, "rb");
    if (!f) { printf("skip %s (no ROM)\n", file); return NULL; }
    fseek(f, 0, SEEK_END);
    long n = ftell(f);
    fseek(f, 0, SEEK_SET);
    uint8_t* rom = malloc((size_t) n);
    if (!rom || fread(rom, 1, (size_t) n, f) != (size_t) n) { fclose(f); free(rom); return NULL; }
    fclose(f);
    *size = (size_t) n;
    return rom;
}

static void source(const char* roms, const char* tmp, const char* file, const char* tag, int least) {
    size_t size = 0;
    uint8_t* rom = load(roms, file, &size);
    if (!rom) return;
    char dir[1100];
    snprintf(dir, sizeof dir, "%s/%s", tmp, tag);
    const char* found = pd_mon_art_source(rom, size);
    int kept = pd_mon_art_keep(rom, size, dir);
    uint8_t frames[PD_MON_ART_FRAMES], pal[32];
    bool pika = pd_mon_art_load(dir, 25, frames, pal);
    bool drawn = false;
    for (int i = 0; i < 512; i++) drawn |= frames[i] != 0;
    if (!found || strcmp(found, tag) || kept < least || !pika || !drawn || pd_mon_art_sources(dir) != 1 ||
        pd_mon_art_keep(rom, size, dir) != 0) {
        printf("FAIL %s: source %s, kept %d of at least %d, PIKACHU %d\n", file, found ? found : "-", kept, least, pika);
        bad++;
    } else
        printf("ok %s: %s, %d kept\n", file, tag, kept);
    checked++;
    free(rom);
}

int main(int argc, char** argv) {
    const char* roms = argc > 1 ? argv[1] : ".";
    char tmp[] = "/tmp/pd-mon-art-XXXXXX";
    if (!mkdtemp(tmp)) return 2;
    source(roms, tmp, "Pokemon Heart and Soul (v2.0.6).gba", "HNS", 386 - 5);
    source(roms, tmp, "Pokemon R.O.W.E. (v2.1.9.1 Experimental).gba", "ROWE", 386 - 7);
    source(roms, tmp, "Pokemon Recharged Yellow (v1.9.7).gba", "RY", 386);
    source(roms, tmp, "Pokemon Emerald Seaglass (v3.0).gba", "SGL", 386);
    size_t size = 0;
    uint8_t* em = load(roms, "Pokemon - Emerald Version (USA, Europe).gba", &size);
    if (em) {
        if (pd_mon_art_source(em, size)) { printf("FAIL retail Emerald read as a source\n"); bad++; }
        checked++;
        free(em);
    }
    char cmd[1200];
    snprintf(cmd, sizeof cmd, "rm -r '%s'", tmp);
    if (system(cmd) != 0) printf("note: %s left behind\n", tmp);
    if (bad) { printf("FAIL follower sprites: %d problem(s)\n", bad); return 1; }
    printf("PASS follower sprites: %d ROM(s) checked\n", checked);
    return 0;
}
