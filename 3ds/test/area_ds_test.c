// The DS games' AREA maps (pd_area_ds.c) against the app's own for the same carts (DsAreaMapTest with DS_AREA_OUT=<folder>: a
// cart's path, the GUIDE's items, then a map a line: its area's floors, a sum of its picture and its markers). The carts are
// only ever read.
//
//   pd_area_ds_test <file> ...
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../core/pd_area_ds.h"

static size_t read_file(void* ctx, uint32_t off, void* buf, size_t len) {
    return fseek(ctx, (long) off, SEEK_SET) ? 0 : fread(buf, 1, len, ctx);
}

static int fails;
static void check(bool ok, const char* rom, int zone, const char* what) {
    if (ok) return;
    if (++fails <= 20) printf("FAIL %s, map %d: %s\n", rom, zone, what);
}

int main(int argc, char** argv) {
    int maps = 0, drawn = 0, marks = 0;
    for (int i = 1; i < argc; i++) {
        static char line[4096];
        FILE* want = fopen(argv[i], "r");
        if (!want || !fgets(line, sizeof line, want)) return printf("can't read %s\n", argv[i]), 1;
        line[strcspn(line, "\n")] = 0;
        const char* rom = strrchr(line, '/') + 1;
        FILE* f = fopen(line, "rb");
        int itemCount = 0, zones = 0;
        struct pd_area_ds* t = f ? pd_area_ds_open(read_file, f) : NULL;
        if (!t || fscanf(want, "%d %d", &itemCount, &zones) != 2) return printf("FAIL %s: no maps\n", rom), 1;
        check(zones == pd_area_ds_zones(t), rom, zones, "another count of maps");
        struct pd_area_ds_item* items = calloc((size_t) itemCount + 1, sizeof *items);
        for (int k = 0; k < itemCount; k++) {
            int hidden;
            if (fscanf(want, "%d %d %d", &hidden, &items[k].flag, &items[k].item) != 3) return 1;
            items[k].hidden = hidden != 0;
        }
        for (int k = 0; k < zones; k++) {
            int zone, place, opens, floors, outdoor, count, at = -1, w = 0, h = 0;
            unsigned long sum;
            if (fscanf(want, "%d %d %d %d %d %lu %d", &zone, &place, &opens, &floors, &outdoor, &sum, &count) != 7) return printf("%s: cut short\n", argv[i]), 1;
            static struct pd_area a;
            const bool found = pd_area_ds_find(t, zone, &a);
            check(place == pd_area_ds_place(t, zone), rom, zone, "another place");
            check((pd_area_ds_place_map(t, place, &at) && at == zone) == (opens != 0), rom, zone, "the map its place opens on");
            check(found == (floors > 0) && (!found || (a.count == floors && a.outdoor == (outdoor != 0))), rom, zone, "another area");
            for (int n = 0; n < floors; n++) {
                int v[5];
                if (fscanf(want, "%d %d %d %d %d", v, v + 1, v + 2, v + 3, v + 4) != 5) return 1;
                const struct pd_area_floor* l = &a.floors[n];
                check(n < a.count && l->num == v[0] && l->width == v[1] && l->height == v[2] && l->originX == v[3] && l->originY == v[4], rom, zone, "a floor");
            }
            uint32_t *px = pd_area_ds_render(t, zone, &w, &h), own = px ? 2166136261u : 0;
            for (int n = 0; px && n < w * h; n++) own = (own ^ px[n]) * 16777619u;
            check(own == (uint32_t) sum, rom, zone, "another picture");
            drawn += px != NULL;
            free(px);
            struct pd_area_marker m[PD_AREA_MAX_MARKERS];
            const int n = pd_area_ds_markers(t, zone, items, itemCount, m, PD_AREA_MAX_MARKERS);
            check(n == count, rom, zone, "its items");
            for (int j = 0; j < count; j++) {
                int v[5];
                if (fscanf(want, "%d %d %d %d %d", v, v + 1, v + 2, v + 3, v + 4) != 5) return 1;
                check(j < n && m[j].hidden == (v[0] != 0) && m[j].x == v[1] && m[j].y == v[2] && m[j].item == v[3] && m[j].flag == v[4], rom, zone, "an item");
            }
            marks += n;
            maps++;
        }
        free(items);
        pd_area_ds_close(t);
        fclose(f);
        fclose(want);
    }
    printf("%d carts, %d maps, %d drawn, %d items, %d failures\n", argc - 1, maps, drawn, marks, fails);
    return fails != 0;
}
