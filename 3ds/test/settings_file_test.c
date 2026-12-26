// SETTINGS FILE on the 3DS / Vita (pd_settings_layout.h over linux/settings_file.c): an export holds settings.ini, every
// game's own settings, BUILT IN cheats and .cheats files, and nothing else of the folder; an import on another console puts
// them in, removes a game's own settings the bundle doesn't have, keeps its states and hunts, and leaves the backup to go
// back to. Run by `make -C 3ds test-settings-file`.
#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <unistd.h>

#include "../host/pd_settings_layout.h"

static void put(const char* dir, const char* name, const char* text) {
    char path[512];
    snprintf(path, sizeof path, "%s/%s", dir, name);
    FILE* f = fopen(path, "wb");
    assert(f);
    fputs(text, f);
    fclose(f);
}

static char* get(const char* dir, const char* name) {
    static char buf[4096];
    char path[512];
    snprintf(path, sizeof path, "%s/%s", dir, name);
    FILE* f = fopen(path, "rb");
    if (!f) return NULL;
    size_t n = fread(buf, 1, sizeof buf - 1, f);
    fclose(f);
    buf[n] = 0;
    return buf;
}

static void folder(const char* root, const char* name) {
    char path[512];
    snprintf(path, sizeof path, "%s/%s", root, name);
    mkdir(path, 0777);
}

int main(void) {
    char a[] = "/tmp/pd_sf_a_XXXXXX", b[] = "/tmp/pd_sf_b_XXXXXX";
    assert(mkdtemp(a) && mkdtemp(b));
    const char* dirs[2] = { a, b };
    for (int i = 0; i < 2; i++) {
        folder(dirs[i], "games");
        folder(dirs[i], "cheats");
        folder(dirs[i], "states");
    }
    // The first console: its settings, a game's own settings and BUILT IN cheats, a cheat file, and what isn't settings.
    put(a, "settings.ini", "theme=5\nspeedchip=1\n");
    put(a, "games/84EE4776-settings.txt", "aspect=1\n");
    put(a, "games/84EE4776-builtin.txt", "5\n");
    put(a, "games/84EE4776-hunts.txt", "hunt\n");
    put(a, "cheats/84EE4776.cheats", "!disabled\n# MONEY\n");
    put(a, "states/game.ss", "state");
    put(a, "library.tsv", "list\n");
    pd_settings_file_use(&PD_SF_3DS);
    char name[96];
    assert(pd_settings_file_export(a, a, 0, "pokedaisy-settings-2026-12-21.txt", name, sizeof name) == 4);
    char* bundle = get(a, name);
    assert(bundle && strstr(bundle, "=== data/settings.ini") && strstr(bundle, "=== data/games/84EE4776-settings.txt") &&
           strstr(bundle, "=== data/games/84EE4776-builtin.txt") && strstr(bundle, "=== data/cheats/84EE4776.cheats"));
    assert(!strstr(bundle, "hunts") && !strstr(bundle, "states") && !strstr(bundle, "library.tsv"));

    // The second console: settings of its own, another game's own settings, a state and a hunt of its own.
    put(b, "settings.ini", "theme=2\n");
    put(b, "games/1F1C08FB-settings.txt", "aspect=3\n");
    put(b, "games/1F1C08FB-hunts.txt", "mine\n");
    put(b, "states/other.ss", "mine");
    char copy[512];
    snprintf(copy, sizeof copy, "cp '%s/%s' '%s/'", a, name, b);
    assert(!system(copy));
    char names[8][96], labels[8][32];
    assert(pd_settings_file_list(b, names, 8) == 1);
    pd_settings_file_label(names[0], labels[0], sizeof labels[0]);
    assert(!strcmp(labels[0], "2026-12-21"));
    assert(pd_settings_file_import(b, b, names[0]) == 4);
    assert(!strcmp(get(b, "settings.ini"), "theme=5\nspeedchip=1\n"));
    assert(get(b, "games/84EE4776-settings.txt") && get(b, "games/84EE4776-builtin.txt") && get(b, "cheats/84EE4776.cheats"));
    assert(!get(b, "games/1F1C08FB-settings.txt"));                     // every game's value now: the bundle had none
    assert(get(b, "games/1F1C08FB-hunts.txt") && get(b, "states/other.ss")); // not settings: kept
    // The settings it replaced, first in the list's end, to go back to.
    int n = pd_settings_file_list(b, names, 8);
    assert(n == 2 && !strcmp(names[1], PD_SETTINGS_FILE_BACKUP));
    pd_settings_file_label(names[1], labels[1], sizeof labels[1]);
    assert(!strcmp(labels[1], "BEFORE THE LAST IMPORT"));
    assert(pd_settings_file_import(b, b, names[1]) > 0 && !strcmp(get(b, "settings.ini"), "theme=2\n"));
    assert(get(b, "games/1F1C08FB-settings.txt"));
    // Not a settings file: refused.
    put(b, "pokedaisy-settings-bad.txt", "something else\n");
    assert(pd_settings_file_import(b, b, "pokedaisy-settings-bad.txt") < 0);
    // The Vita's list adds vita.ini.
    put(a, "vita.ini", "positional=1\n");
    pd_settings_file_use(&PD_SF_VITA);
    assert(pd_settings_file_export(a, a, 0, "pokedaisy-settings-vita.txt", name, sizeof name) == 5);
    pd_settings_file_use(NULL);
    snprintf(copy, sizeof copy, "rm -rf '%s' '%s'", a, b);
    if (system(copy)) return 1;
    puts("PASS settings file on the 3DS / Vita: export, import, the backup, what stays");
    return 0;
}
