// RIDE ON (pd_ride.c) on the retail carts, the app's RideOnTest's checks: each hero's bike sheets found and rewritten
// whole (FireRed / LeafGreen's one, Emerald / Ruby / Sapphire's Mach and Acro bikes), the rider's upper body kept where
// the vehicle leaves it, the sprite's size, palette and exhaust. A cart that isn't there is skipped.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../core/pd_game.h"
#include "../core/pd_ride.h"

static int bad, checked;
static uint8_t rom[16 << 20];

static bool load(struct pd_game* g, const char* dir, const char* name, unsigned id) {
    char p[2048];
    snprintf(p, sizeof p, "%s/%s", dir, name);
    FILE* f = fopen(p, "rb");
    if (!f) {
        printf("skip %s (no ROM)\n", name);
        return false;
    }
    size_t n = fread(rom, 1, sizeof rom, f);
    fclose(f);
    memset(g, 0, sizeof *g);
    pd_game_detect(g, rom, n);
    g->rom = rom;
    g->romSize = n;
    g->loadId = id;
    pd_game_identify(g);
    return true;
}

// A frame's pixel (x, y) of a 4x4-tile sheet.
static int pixel(const uint8_t* sheet, int k, int x, int y) {
    const int t = (y / 8) * 4 + x / 8, i = (y % 8) * 4 + (x % 8) / 2;
    const int v = sheet[k * 512 + t * 32 + i];
    return x & 1 ? v >> 4 : v & 15;
}

int main(int argc, char** argv) {
    const char* dir = argc > 1 ? argv[1] : ".";
    static const struct { const char* file; int sheets; } CARTS[] = {
        { "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba", 1 },
        { "Pokemon - LeafGreen Version (USA).gba", 1 },
        { "Pokemon - Emerald Version (USA, Europe).gba", 2 },
        { "Pokemon - Ruby Version (USA, Europe) (Rev 2).gba", 2 },
        { "Pokemon - Sapphire Version (USA, Europe) (Rev 1).gba", 2 },
    };
    for (unsigned c = 0; c < sizeof CARTS / sizeof *CARTS; c++) {
        struct pd_game g;
        if (!load(&g, dir, CARTS[c].file, 300 + c)) continue;
        checked++;
        if (!pd_ride_supported(&g)) {
            printf("FAIL %s: not offered\n", CARTS[c].file);
            bad++;
        }
        for (int female = 0; female < 2; female++)
            for (int vehicle = 1; vehicle <= PD_RIDE_VEHICLES; vehicle++) {
                struct pd_ride_block b[4];
                const int n = pd_ride_blocks(&g, female, vehicle, b, 4);
                if (n != CARTS[c].sheets) {
                    printf("FAIL %s: hero %d vehicle %d: %d sheets, want %d\n", CARTS[c].file, female, vehicle, n,
                           CARTS[c].sheets);
                    bad++;
                }
                const struct pd_ride_art* art = &pd_ride_vehicles[vehicle - 1];
                for (int i = 0; i < n; i++) {
                    if (b[i].len != 9 * 512 && b[i].len != 27 * 512) {
                        printf("FAIL %s: a sheet of %d bytes\n", CARTS[c].file, b[i].len);
                        bad++;
                    }
                    if (pd_crc32(rom + b[i].off, (size_t) b[i].len) != b[i].crc) {
                        printf("FAIL %s: the block's CRC isn't the file's\n", CARTS[c].file);
                        bad++;
                    }
                    // Above the cut, where the vehicle has nothing, the rider's own pixels stay (the standing frames).
                    for (int view = 0; view < 3; view++)
                        for (int y = 0; y < art->cut[view]; y++)
                            for (int x = 0; x < 32; x++) {
                                const int v = art->views[view][y * 32 + x];
                                if (v & 0xC0) continue;
                                const int before = pixel(rom + b[i].off, view, x, y), after = pixel(b[i].data, view, x, y);
                                if (before && before != after) {
                                    printf("FAIL %s: view %d's rider changed at %d,%d\n", CARTS[c].file, view, x, y);
                                    bad++;
                                    y = 99, x = 99;
                                }
                            }
                    free(b[i].data);
                }
            }
    }
    static uint8_t frames[PD_RIDE_SPRITE_BYTES], pal[32];
    int width = 0;
    if (pd_ride_sprite(0, frames, pal, &width)) { printf("FAIL the bike has a sprite\n"); bad++; }
    for (int v = 1; v <= PD_RIDE_VEHICLES; v++) {
        if (!pd_ride_sprite(v, frames, pal, &width) || width != 32 || (int8_t) frames[3 * 1024 + 12 * 64] != -128 ||
            !(pal[2] | pal[3])) {
            printf("FAIL vehicle %d's sprite\n", v);
            bad++;
        }
    }
    if (bad) {
        printf("%d failures\n", bad);
        return 1;
    }
    printf("PASS RIDE ON: %d cart(s) checked (the bike sheets, the rider, the sprites)\n", checked);
    return 0;
}
