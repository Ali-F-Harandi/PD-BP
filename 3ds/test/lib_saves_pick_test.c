// SAVE EDITOR / TRADE SAVES' game list (pd_library_saves.c's editable): only a GBA or Game Boy cart the library knows as
// retail is offered. A 16 MB hack under a retail code can lay its save out its own way (Recharged Yellow, FireRed & LeafGreen+,
// Emerald Legacy), and a game still being hashed isn't known yet. make -C 3ds test-lib-saves
#include <stdio.h>
#include <string.h>

#include "../core/pd_library.h"
#include "../core/pd_library_internal.h"

static struct pd_library lib;

static void add(const char* file, const char* code, long size, bool named, bool hack) {
    struct pd_library_game* g = &lib.games[lib.count++];
    memset(g, 0, sizeof *g);
    g->file = file;
    snprintf(g->code, sizeof g->code, "%s", code);
    g->size = size;
    g->console = PD_CONSOLE_GBA;
    g->named = named;
    g->hack = hack;
}

// A Game Boy cart: [sha1] what hashing it said, "" = known by its file name alone.
static void add_gb(const char* file, const char* sha1, bool hack) {
    add(file, "", 1024 * 1024, true, hack);
    struct pd_library_game* g = &lib.games[lib.count - 1];
    g->console = PD_CONSOLE_GB;
    snprintf(g->sha1, sizeof g->sha1, "%s", sha1);
}

int main(void) {
    const long mb16 = 16L * 1024 * 1024;
    add("Pokemon - FireRed Version (USA, Europe) (Rev 1).gba", "BPRE", mb16, true, false); // 0: retail
    add("Pokemon FireRed & LeafGreen+ (v1.5.1).gba", "BPRE", mb16, true, true);           // 1: a hack, hashed
    add("Some Emerald.gba", "BPEE", mb16, false, true);                                    // 2: still being hashed
    add("Pokemon Unbound (v2.1.1.1).gba", "BPRE", 2 * mb16, true, true);                   // 3: 32 MB
    add("Pokemon - Emerald Version (USA, Europe).gba", "BPEE", mb16, true, false);         // 4: retail
    add_gb("RED.gb", "ea9bcae617fdf159b045185467ae58b2e4a48b9a", false);                    // 5: retail Red
    add_gb("Some Red.gb", "0123456789abcdef0123456789abcdef01234567", true);               // 6: a hack
    lib.list.count = 0;
    lib_saves_reset();
    lib_saves_open(&lib, 1);
    const struct lib_list* list = lib_saves_list(&lib);
    int fails = 0;
    if (!list || list->count != 3 || list->items[0] != 0 || list->items[1] != 4 || list->items[2] != 5) {
        printf("FAIL: the pick lists %d game(s):", list ? list->count : -1);
        for (int i = 0; list && i < list->count; i++) printf(" %d", list->items[i]);
        printf(" (want 0 4 5)\n");
        fails++;
    }
    if (!fails) printf("PASS the save tools offer only the retail carts (hacks and unhashed games left out)\n");
    return fails ? 1 : 0;
}
