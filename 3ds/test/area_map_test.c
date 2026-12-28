// pd_area_map.c against the app's AreaMapTest on the player's own ROMs (ROM_DIR; a ROM not there is skipped): the right
// floors in the right order, towns as one floor, what opens on its AREA map, the markers, and every floor drawing.
//   make -C 3ds test-area-map [ROM_DIR=...]
#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../core/pd_area_map.h"
#include "../core/pd_game.h"
#include "../core/pd_romart.h"

static const char* romDir;

static bool load(struct pd_game* g, const char* name, uint32_t* crc) {
    char path[1024];
    snprintf(path, sizeof path, "%s/%s", romDir, name);
    FILE* f = fopen(path, "rb");
    if (!f) {
        printf("skip %s (not in ROM_DIR)\n", name);
        return false;
    }
    fseek(f, 0, SEEK_END);
    long n = ftell(f);
    fseek(f, 0, SEEK_SET);
    uint8_t* rom = malloc((size_t) n);
    assert(rom && fread(rom, 1, (size_t) n, f) == (size_t) n);
    fclose(f);
    memset(g, 0, sizeof *g);
    pd_game_detect(g, rom, (size_t) n);
    g->rom = rom;
    g->romSize = (size_t) n;
    *crc = pd_crc32(rom, (size_t) n);
    return true;
}

static void labels(const struct pd_game* g, const struct pd_area_tables* t, int group, int num, const char* want) {
    struct pd_area a;
    assert(pd_area_find(g, t, group, num, &a));
    char got[256] = "";
    for (int i = 0; i < a.count; i++) {
        if (i) strcat(got, " ");
        strcat(got, a.floors[i].label);
    }
    if (strcmp(got, want)) {
        printf("FAIL map %d.%d: floors \"%s\", want \"%s\"\n", group, num, got, want);
        exit(1);
    }
}

static bool opens_on(const struct pd_game* g, const struct pd_area_tables* t, int group, int num, int ag, int an) {
    struct pd_area a;
    assert(pd_area_find(g, t, ag, an, &a));
    return pd_area_opens_on(&a, group, num);
}

// Every floor of the area draws in more than a few colours.
static void draws(const struct pd_game* g, const struct pd_area_tables* t, int group, int num) {
    struct pd_area a;
    assert(pd_area_find(g, t, group, num, &a));
    for (int i = 0; i < a.count; i++) {
        int w, h;
        uint32_t* px = pd_area_render(g, t, a.floors[i].group, a.floors[i].num, &w, &h);
        assert(px && w == a.floors[i].width * 16 && h == a.floors[i].height * 16);
        uint32_t seen[8];
        int n = 0;
        for (int k = 0; k < w * h && n < 8; k++) {
            bool dup = false;
            for (int j = 0; j < n; j++) dup |= seen[j] == px[k];
            if (!dup) seen[n++] = px[k];
        }
        assert(n >= 8);
        free(px);
    }
}

int main(void) {
    romDir = getenv("ROM_DIR");
    if (!romDir) romDir = ".";
    struct pd_game g;
    uint32_t crc;
    int checked = 0;
    if (load(&g, "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba", &crc)) {
        const struct pd_area_tables* t = pd_area_tables_for(&g, crc);
        assert(t);
        labels(&g, t, 1, 1, "1 2 3");                                 // Mt. Moon: 1F, B1F, B2F by map order
        labels(&g, t, 1, 47, "1F 2F 3F 4F 5F 6F 7F 8F 9F 10F 11F");  // Silph Co., its elevator left out
        labels(&g, t, 1, 44, "B4F B3F B2F B1F");                      // the Rocket Hideout, from B3F
        labels(&g, t, 10, 0, "1F 2F 3F 4F 5F RF");                    // Celadon's department store
        labels(&g, t, 10, 6, "1F 2F 3F 4F 5F RF 1");                  // ... from inside its elevator
        struct pd_area town;
        assert(pd_area_find(&g, t, 3, 0, &town) && town.outdoor && town.count == 1);
        assert(!opens_on(&g, t, 5, 4, 5, 4));  // Viridian's Pokemon Center: a screen, the region map first
        assert(opens_on(&g, t, 1, 56, 1, 56)); // Silph Co. 10F (17 x 19)
        assert(!opens_on(&g, t, 1, 58, 1, 56)); // its elevator
        assert(opens_on(&g, t, 1, 5, 1, 5));   // the S.S. Anne's corridor
        assert(!opens_on(&g, t, 1, 12, 1, 5)); // a cabin
        draws(&g, t, 1, 1);
        draws(&g, t, 1, 47);
        free((void*) g.rom);
        checked++;
    }
    if (load(&g, "Pokemon - Emerald Version (USA, Europe).gba", &crc)) {
        const struct pd_area_tables* t = pd_area_tables_for(&g, crc);
        assert(t);
        labels(&g, t, 24, 15, "1 2 3 4 5 6"); // Mt. Pyre 1F - 6F, whichever floor the player is on
        labels(&g, t, 24, 20, "1 2 3 4 5 6");
        struct pd_area a;
        assert(pd_area_find(&g, t, 0, 0, &a) && a.outdoor && a.count == 1);
        // Meteor Falls 1F: its four item balls, each with its flag.
        struct pd_area_marker m[PD_AREA_MAX_MARKERS];
        int n = pd_area_markers(&g, t, 24, 0, m, PD_AREA_MAX_MARKERS);
        assert(n == 4 && !m[0].hidden && m[0].x == 2 && m[0].y == 4 && m[0].flag);
        assert(pd_area_marker_hit(m, n, 2.5f, 4.6f, 0.75f) == 0 && pd_area_marker_hit(m, n, 9.0f, 9.0f, 0.75f) < 0);
        draws(&g, t, 24, 0);
        draws(&g, t, 0, 7); // Fortree City
        free((void*) g.rom);
        checked++;
    }
    if (load(&g, "Pokemon Unbound (v2.1.1.1).gba", &crc)) {
        const struct pd_area_tables* t = pd_area_tables_for(&g, crc);
        assert(t);
        // Thundercap Mt.: four floors, several maps on some (its unnumbered side room has no chip).
        labels(&g, t, 53, 1, "1F 2F 2F-2 3F 3F-2 3F-3 3F-4 4F 4F-2 4F-3");
        free((void*) g.rom);
        checked++;
    }
    if (load(&g, "Pokemon Wishes of Tomorrow (v1.3.2).gba", &crc)) {
        const struct pd_area_tables* t = pd_area_tables_for(&g, crc);
        assert(t && t->groundBalls);
        // Walnut Woods: three balls painted into the map, taken through a sign's script.
        struct pd_area_marker m[PD_AREA_MAX_MARKERS];
        int n = pd_area_markers(&g, t, 0, 72, m, PD_AREA_MAX_MARKERS);
        assert(n == 3 && !m[0].hidden && m[0].x == 27 && m[0].y == 25 && m[0].item == 595 && m[0].flag == 0x44);
        assert(m[1].flag == 0x45 && m[2].flag == 0x28C);
        free((void*) g.rom);
        checked++;
    }
    // Another ROM's tables don't read as this one's.
    if (load(&g, "Pokemon - Emerald Version (USA, Europe).gba", &crc)) {
        assert(!pd_area_tables_for(&g, 0x84ee4776u)); // FireRed rev 1's row
        free((void*) g.rom);
    }
    printf("PASS AREA maps: %d ROMs checked (floors, towns, what opens on the AREA map, markers, drawing)\n", checked);
    return 0;
}
