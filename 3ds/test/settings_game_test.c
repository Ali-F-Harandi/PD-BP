// Per-game settings (pd_settings_save_game & co.): the rules of the app's GameSettingsStore on settings.ini files.
#include "../core/pd_settings.h"

#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static char dir[512], all[600], own[600];

static bool file_has(const char* path, const char* line) {
    FILE* f = fopen(path, "r");
    if (!f) return false;
    char buf[160];
    bool found = false;
    while (fgets(buf, sizeof buf, f)) {
        buf[strcspn(buf, "\r\n")] = 0;
        if (!strcmp(buf, line)) found = true;
    }
    fclose(f);
    return found;
}

static bool exists(const char* path) {
    FILE* f = fopen(path, "r");
    if (f) fclose(f);
    return f != NULL;
}

int main(void) {
    const char* tmp = getenv("TMPDIR");
    snprintf(dir, sizeof dir, "%s", tmp && *tmp ? tmp : "/tmp");
    snprintf(all, sizeof all, "%s/pd_settings_game_all.ini", dir);
    snprintf(own, sizeof own, "%s/pd_settings_game_own.ini", dir);
    remove(all);
    remove(own);
    assert(pd_settings_per_game_key("ff") && pd_settings_per_game_key("scene3") && pd_settings_per_game_key("aspect"));
    assert(!pd_settings_per_game_key("theme") && !pd_settings_per_game_key("volume") && !pd_settings_per_game_key("lang"));

    struct pd_settings s;
    pd_settings_defaults(&s);
    // ALL GAMES with no game file: everything goes to settings.ini, no game file.
    s.ffSpeed = 3;
    s.theme = 2;
    assert(pd_settings_save_game(&s, all, own, false));
    assert(file_has(all, "ff=3") && file_has(all, "theme=2") && !exists(own));

    // THIS GAME: a per-game key that changes goes to the game's file, settings.ini keeps every game's value; a key no
    // game keeps its own value of (THEME) still goes to settings.ini.
    assert(pd_settings_set_game_this(own, true) && pd_settings_game_this(own));
    s.ffSpeed = 5;
    s.reusableTms = true;
    s.theme = 4;
    assert(pd_settings_save_game(&s, all, own, true));
    assert(file_has(all, "ff=3") && file_has(all, "reusabletms=0") && file_has(all, "theme=4"));
    assert(file_has(own, "ff=5") && file_has(own, "reusabletms=1") && !file_has(own, "theme=4"));
    char keys[200];
    assert(pd_settings_game_keys(own, keys, sizeof keys) == 2);
    assert(strstr(keys, " ff ") && strstr(keys, " reusabletms "));

    // Loading: every game's values with this game's over them.
    struct pd_settings l;
    assert(pd_settings_load_game(&l, all, own));
    assert(l.ffSpeed == 5 && l.reusableTms && l.theme == 4);
    // Another game (no file of its own) gets every game's.
    char other[600];
    snprintf(other, sizeof other, "%s/pd_settings_game_other.ini", dir);
    remove(other);
    assert(pd_settings_load_game(&l, all, other));
    assert(l.ffSpeed == 3 && !l.reusableTms && l.theme == 4);

    // ALL GAMES again: a key the game has its own value of still changes the game's value; the rest every game's.
    assert(pd_settings_set_game_this(own, false) && !pd_settings_game_this(own));
    pd_settings_load_game(&s, all, own);
    s.ffSpeed = 6;
    s.instantText = true;
    assert(pd_settings_save_game(&s, all, own, false));
    assert(file_has(own, "ff=6") && file_has(all, "ff=3"));
    assert(file_has(all, "instanttext=1") && !file_has(own, "instanttext=1"));

    // RESET THIS GAME: its values gone (the file with them), every game's back.
    assert(pd_settings_set_game_this(own, true));
    assert(pd_settings_reset_game(own));
    assert(pd_settings_game_this(own) && pd_settings_game_keys(own, keys, sizeof keys) == 0);
    pd_settings_load_game(&l, all, own);
    assert(l.ffSpeed == 3 && !l.reusableTms && l.instantText);
    assert(pd_settings_set_game_this(own, false) && !exists(own));

    remove(all);
    remove(own);
    printf("PASS per-game settings: scope, store, load, reset\n");
    return 0;
}
