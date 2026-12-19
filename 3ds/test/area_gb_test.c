// AREA maps on the Game Boy games (pd_area_gb.c) vs the app's Gen1AreaMapTest / Gen2AreaMapTest: the floors of the places
// players get lost in, a shop with none, a town alone, Sprout Tower's floors and the pictures' sizes. A cart that isn't in
// GB_ROM_DIR is skipped.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../core/pd_area_map.h"
#include "../core/pd_game.h"
#include "../core/pd_map.h"

static int bad;

static bool load(struct pd_game* g, const char* dir, const char* name, unsigned id) {
    static uint8_t rom[4][2 << 20];
    char p[2048];
    snprintf(p, sizeof p, "%s/%s", dir, name);
    FILE* f = fopen(p, "rb");
    if (!f) {
        printf("skip %s (no ROM)\n", name);
        return false;
    }
    size_t n = fread(rom[id % 4], 1, sizeof rom[0], f);
    fclose(f);
    memset(g, 0, sizeof *g);
    pd_game_detect(g, rom[id % 4], n);
    g->rom = rom[id % 4];
    g->romSize = n;
    g->loadId = id;
    pd_game_identify(g);
    return true;
}

static void labels(const struct pd_game* g, const struct pd_area_tables* t, int group, int num, const char* want) {
    struct pd_area a;
    char got[256] = "";
    if (pd_area_find(g, t, group, num, &a))
        for (int i = 0; i < a.count; i++) {
            strcat(got, i ? "," : "");
            strcat(got, a.floors[i].label);
        }
    if (strcmp(got, want)) {
        printf("FAIL %d:%02x floors '%s', want '%s'\n", group, num, got, want);
        bad++;
    }
}

static bool floor_is(const struct pd_area_floor* f, int w, int h, int ox, int oy) {
    if (f->width == w && f->height == h && f->originX == ox && f->originY == oy) return true;
    printf("  %dx%d origin %d,%d, want %dx%d origin %d,%d\n", f->width, f->height, f->originX, f->originY, w, h, ox, oy);
    return false;
}

static void drawn(const struct pd_game* g, const struct pd_area_tables* t, const struct pd_area* a, const char* what) {
    for (int i = 0; i < a->count; i++) {
        int w = 0, h = 0;
        uint32_t* px = pd_area_render(g, t, a->floors[i].group, a->floors[i].num, &w, &h);
        if (!px || w != a->floors[i].width * 16 || h != a->floors[i].height * 16) {
            printf("FAIL %s floor %d drawn %dx%d\n", what, i, w, h);
            bad++;
        }
        free(px);
    }
}

int main(int argc, char** argv) {
    const char* dir = argc > 1 ? argv[1] : ".";
    int checked = 0;
    static const char* const GEN1[] = {
        "Pokemon - Red Version (USA, Europe) (SGB Enhanced).gb", "Pokemon - Blue Version (USA, Europe) (SGB Enhanced).gb",
        "Pokemon - Yellow Version - Special Pikachu Edition (USA, Europe) (CGB+SGB Enhanced).gb",
    };
    for (unsigned k = 0; k < 3; k++) {
        struct pd_game g;
        if (!load(&g, dir, GEN1[k], 200 + k)) continue;
        const struct pd_area_tables* t = pd_area_tables_for(&g, 0);
        if (!t || !t->gb) {
            printf("FAIL %s: no tables\n", GEN1[k]);
            bad++;
            continue;
        }
        checked++;
        labels(&g, t, 0, 0x3B, "B2F,B1F,1F");             // Mt. Moon
        labels(&g, t, 0, 0x52, "B1F,1F");                 // Rock Tunnel
        labels(&g, t, 0, 0x90, "1F,2F,3F,4F,5F,6F,7F");   // Pokemon Tower
        labels(&g, t, 0, 0xB5, "1F,2F,3F,4F,5F,6F,7F,8F,9F,10F,11F"); // Silph Co.
        labels(&g, t, 0, 0xC0, "B4F,B3F,B2F,B1F,1F");     // Seafoam Islands
        labels(&g, t, 0, 0x6C, "1F,2F,3F");               // Victory Road
        labels(&g, t, 0, 0xC7, "B4F,B3F,B2F,B1F");        // Rocket Hideout
        labels(&g, t, 0, 0xA5, "B1F,1F,2F,3F");           // Pokemon Mansion
        labels(&g, t, 0, 0xE4, "B1F,1F,2F");              // Cerulean Cave
        struct pd_area a;
        if (pd_area_find(&g, t, 0, 0x7A, &a)) { printf("FAIL %s: an area in Celadon Mart\n", GEN1[k]); bad++; }
        // Pallet Town (10 x 9 blocks): Route 1 above, Route 21 below, five blocks of each (Gen1AreaMapTest).
        if (!pd_area_find(&g, t, 0, 0x00, &a) || !a.outdoor || a.count != 1 || !floor_is(&a.floors[0], 20, 38, 0, 10) ||
            pd_area_opens_on(&a, 0, 0)) {
            printf("FAIL %s: Pallet Town and what joins it\n", GEN1[k]);
            bad++;
        } else drawn(&g, t, &a, "Pallet Town");
        // Viridian City (20 x 18): Route 2 above, Route 22 to the west, Route 1 below.
        if (!pd_area_find(&g, t, 0, 0x01, &a) || !floor_is(&a.floors[0], 50, 56, 10, 10)) {
            printf("FAIL %s: Viridian City and what joins it\n", GEN1[k]);
            bad++;
        } else drawn(&g, t, &a, "Viridian City");
        // Every town and route drawn at its size.
        for (int n = 0; n < 0x25; n++)
            if (pd_area_find(&g, t, 0, n, &a)) drawn(&g, t, &a, "a town or route");
        if (pd_area_find(&g, t, 0, 0x3B, &a)) drawn(&g, t, &a, "Mt. Moon");
        if (pd_area_find(&g, t, 0, 0xB5, &a)) drawn(&g, t, &a, "Silph Co.");
    }
    static const char* const GEN2[] = {
        "Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc", "Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc",
    };
    for (unsigned k = 0; k < 2; k++) {
        struct pd_game g;
        if (!load(&g, dir, GEN2[k], 210 + k)) continue;
        const struct pd_area_tables* t = pd_area_tables_for(&g, 0);
        if (!t || !t->gb) {
            printf("FAIL %s: no tables\n", GEN2[k]);
            bad++;
            continue;
        }
        checked++;
        struct pd_area a;
        if (k == 0) {
            // Sprout Tower: its floors in the game's order, bigger than a screen.
            labels(&g, t, 3, 2, "1,2,3");
            if (!pd_area_find(&g, t, 3, 2, &a) || a.floors[0].group != 3 || a.floors[0].num != 1 ||
                a.floors[0].width != 20 || a.floors[0].height != 16 || !pd_area_opens_on(&a, 3, 2)) {
                printf("FAIL Crystal: Sprout Tower\n");
                bad++;
            } else drawn(&g, t, &a, "Sprout Tower");
            if (!pd_area_find(&g, t, 3, 57, &a) || a.count != 4) { printf("FAIL Crystal: the cave's 4 floors\n"); bad++; }
            // Violet City (20 x 18 blocks): Route 36 west, Route 31 east, Route 32 south (Gen2AreaMapTest).
            if (!pd_area_find(&g, t, 10, 5, &a) || !a.outdoor || pd_area_opens_on(&a, 10, 5) ||
                !floor_is(&a.floors[0], 60, 46, 10, 0)) {
                printf("FAIL Crystal: Violet City and what joins it\n");
                bad++;
            } else {
                drawn(&g, t, &a, "Violet City");
                int w = 0, h = 0;
                uint32_t* px = pd_area_render(&g, t, 10, 5, &w, &h);
                // Below Route 36 (west, 18 steps tall) nothing: see-through.
                if (!px || px[700 * w + 10] != PD_MAP_CLEAR) { printf("FAIL Crystal: below Route 36 drawn\n"); bad++; }
                free(px);
            }
        }
        // Every map of every group: a town or route drawn at its size, an area's floors too.
        for (int gr = 1; gr <= 26; gr++)
            for (int n = 1; n < 80; n++) {
                if (!pd_area_find(&g, t, gr, n, &a)) continue;
                if (!pd_area_worth(&a) || pd_area_index(&a, gr, n) < 0) {
                    printf("FAIL %s %d:%d not on its own area\n", GEN2[k], gr, n);
                    bad++;
                }
            }
    }
    if (bad) return 1;
    printf("PASS Game Boy AREA maps: %d cart(s) checked (floors, a shop, towns, the pictures)\n", checked);
    return 0;
}
