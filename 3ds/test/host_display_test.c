/* Optional host scaling capability; default 3DS UI stays unchanged. */
#include "../core/pd_battle_numbers.h"
#include "../core/pd_dex.h"
#include "../core/pd_gb.h"
#include "../core/pd_settings.h"
#include "../core/pd_shiny_odds.h"
#include "../core/pd_ui_internal.h"
#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
static uint32_t pixels[512*384];
static bool has(const struct pd_ui* ui,int id) {
    for(int i=0;i<ui->hitCount;i++)if(ui->hits[i].id==id)return true;
    return false;
}
static const struct pd_host_info noHost={0};
// PD_SHOT_DIR=<dir>: the canvas as a PPM there, to look at a row by eye.
static void shot(const struct pd_canvas* c,const char* name) {
    char path[512];
    snprintf(path, sizeof path, "%s/%s", getenv("PD_SHOT_DIR"), name);
    FILE* f = fopen(path, "wb");
    if (!f) return;
    fprintf(f, "P6\n%d %d\n255\n", c->w, c->h);
    for (int i = 0; i < c->w * c->h; i++) {
        const uint32_t p = c->px[i];
        fputc((p >> 16) & 255, f); fputc((p >> 8) & 255, f); fputc(p & 255, f);
    }
    fclose(f);
}
static void tap(struct pd_ui* ui,int id) {
    for(int i=0;i<ui->hitCount;i++)if(ui->hits[i].id==id) {
        struct pd_hit h=ui->hits[i];pd_ui_touch(ui,h.x+1,h.y+1,true);pd_ui_touch(ui,h.x+1,h.y+1,false);return;
    }
    assert(!"no such hit");
}
static void test_dex_machine_tables(void) {
    static const uint8_t bulbasaur[] = {0x20, 0x07, 0x35, 0x84, 0x08, 0x1E, 0xE4, 0};
    uint8_t rom[256] = {0x08, 0x01, 0x51, 0x01, 0x60, 0x01, 0x5b, 0x01};
    rom[100] = 15; // HM01 CUT
    rom[10] = 92;  // TM06 TOXIC
    memcpy(rom + 136, bulbasaur, sizeof bulbasaur);
    struct pd_config cfg = {.dexTmhmMoves=0x08000000, .dexTmhm=0x08000080};
    struct pd_game game = {.rom=rom, .romSize=sizeof rom, .cfg=&cfg};
    struct pd_machine_move machines[58];
    assert(pd_machine_moves(&game, 1, machines, 58) == 19);
    assert(machines[0].number == 6 && !machines[0].hm && machines[0].move == 92);
    assert(machines[15].number == 1 && machines[15].hm && machines[15].move == 15);
    rom[100] = 0;
    assert(pd_machine_moves(&game, 1, machines, 58) == -1);

    const struct pd_dex_x layout = {.stride=8, .levelUpOff=0, .teachableOff=4};
    cfg.expansion = &layout;
    cfg.speciesInfo = 0x08000090;
    const uint8_t ptrs[] = {0xA0, 0, 0, 8, 0xB0, 0, 0, 8};
    const uint8_t level[] = {33, 0, 1, 0, 0xff, 0xff, 0, 0};
    const uint8_t teach[] = {15, 0, 15, 0, 92, 0, 0xff, 0xff};
    memcpy(rom + 0x98, ptrs, sizeof ptrs);
    memcpy(rom + 0xA0, level, sizeof level);
    memcpy(rom + 0xB0, teach, sizeof teach);
    struct pd_level_move learn[2];
    assert(pd_dex_level_moves(&game, 1, learn, 2) == 1);
    assert(learn[0].move == 33 && learn[0].level == 1);
    assert(pd_machine_moves(&game, 1, machines, 58) == 2);
    assert(machines[0].move == 15 && machines[0].number == 0 && machines[1].move == 92);
}

static void test_dex_evolutions(void) {
    uint8_t rom[160] = {[40]=4, [42]=16, [44]=2, [80]=4, [82]=32, [84]=3};
    struct pd_config cfg = {.dexEvolutions=0x08000000, .speciesCount=4};
    struct pd_game game = {.rom=rom, .romSize=sizeof rom, .cfg=&cfg, .guide=PD_GUIDE_EMERALD};
    struct pd_dex_evolution links[4];
    assert(pd_dex_evolutions(&game, 2, links, 4) == 2);
    assert(links[0].from == 1 && links[0].to == 2 && links[0].parameter == 16);
    assert(links[1].from == 2 && links[1].to == 3 && links[1].parameter == 32);
    game.guide = PD_GUIDE_EMERALD_LEGACY;
    assert(pd_dex_evolutions(&game, 2, links, 4) == -1);
    game.guide = PD_GUIDE_EMERALD;
    rom[42] = 15;
    assert(pd_dex_evolutions(&game, 2, links, 4) == -1);
}

static void test_crystal_guide(void) {
    struct pd_settings settings = {0};
    struct pd_ui ui;
    pd_ui_init(&ui, &settings);
    ui.tab = PD_TAB_GUIDE;
    ui.guideController = true;
    const struct pd_config cfg = {.gb=&pd_gb_crystal};
    const struct pd_game game = {.cfg=&cfg, .kind=PD_GAME_GB, .guide=PD_GUIDE_GB_CRYSTAL};
    const struct pd_snapshot snap = {.valid=true, .flagsOk=true};
    struct pd_canvas canvas;
    pd_canvas_init(&canvas, 341, 256, pixels);
    pd_ui_draw(&ui, &canvas, &game, &snap, &noHost);
    assert(ui.overlay == PD_OVERLAY_GUIDE_NOTICE);
    pd_ui_guide_control(&ui, 1, 0, true);
    assert(ui.overlay == PD_OVERLAY_NONE && settings.guideNotice);
    pd_ui_guide_control(&ui, 0, 1, false);
    assert(ui.guidePage == 0 && ui.guidePageFocus == 1);
    pd_ui_guide_control(&ui, 0, 0, true);
    assert(ui.guidePage == 1 && ui.guideRowFocus == -1);
    pd_ui_draw(&ui, &canvas, &game, &snap, &noHost);
    assert(has(&ui, HIT_GUIDE_ROW));
    pd_ui_guide_control(&ui, 1, 0, false);
    pd_ui_guide_control(&ui, 0, 0, true);
    assert(ui.guideOpen == 0 && ui.guideLevel == 1);
    assert(pd_ui_back(&ui) && ui.guideOpen == -1);
    // The default touch host still uses the same guide page and row hit targets.
    ui.guideController = false;
    pd_ui_draw(&ui, &canvas, &game, &snap, &noHost);
    tap(&ui, HIT_GUIDE_PAGE);
    assert(ui.guidePage == 0);
}

static const char* test_pocket_name(void* ctx, int pocket) {
    (void) ctx;
    const char* names[] = {"ALL", "KEY", "ITEMS", "BALLS"};
    return names[pocket];
}

static const char* test_bag_name(void* ctx, int item) {
    (void) ctx;
    const char* names[] = {"", "Antidote", "Potion", "X Attack"};
    return names[item];
}

static bool test_bag_item(void* ctx, int row, int* pocket, struct pd_item* out, bool* quantity) {
    *out = ((const struct pd_item*)ctx)[row];
    *pocket = row == 2 ? 3 : 2;
    *quantity = true;
    return true;
}

static void test_handheld_navigation(void) {
    struct pd_settings settings;
    pd_settings_defaults(&settings);
    struct pd_ui ui;
    pd_ui_init(&ui, &settings);
    ui.shoulderTabs = true;
    ui.tab = PD_TAB_SETTINGS;
    struct pd_game game = {0};
    struct pd_snapshot snap = {.valid=true};
    struct pd_host_info host = {
        .batteryPct=-1, .hideScreenMode=true, .frontendOwnsPlayback=true,
        .hasExpand=true, .expandGame=true, .hasHud=true, .hasQuickMenu=true, .hasButtonRows=true,
    };
    struct pd_canvas canvas;
    pd_canvas_init(&canvas, 240, 180, pixels);
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    assert(ui.settingsNavId == HIT_SETTING + SETTING_ASPECT);
    assert(pd_ui_settings_control(&ui, 1, false));
    assert(ui.settingsNavId == HIT_SETTING + SETTING_HUD);
    assert(pd_ui_settings_control(&ui, 20, false));
    // The last row: LANGUAGE (APP, the app's last group). Above it CONTROLS' HUD CURSOR BUTTON, QUICK MENU BUTTON and QUICK
    // MENU, then COMPANION's TAB BAR (the app's groups and order).
    assert(ui.settingsNavId == HIT_SETTING + SETTING_LANGUAGE && ui.settingsScroll > 0);
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    assert(has(&ui, ui.settingsNavId));
    assert(pd_ui_settings_control(&ui, -1, false));
    assert(ui.settingsNavId == HIT_SETTING + SETTING_HUD_BTN);
    assert(pd_ui_settings_control(&ui, -3, false));
    assert(ui.settingsNavId == HIT_SETTING + SETTING_TAB_BAR);
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    assert(has(&ui, ui.settingsNavId));
    assert(pd_ui_settings_control(&ui, 0, true) && ui.overlay == PD_OVERLAY_TAB_BAR);
    // TAB BAR offers only the tabs this game has (GitHub #1346): no card, DEX or achievements in a game without them.
    {
        enum pd_tab tabs[UI_BAR_CHOICES];
        const int n = ui_configurable_tabs(&ui, tabs);
        assert(n > 0 && n == pd_ui_tab_menu_count(&ui));
        for (int i = 0; i < n; i++)
            assert(tabs[i] != PD_TAB_CARD && tabs[i] != PD_TAB_DEX && tabs[i] != PD_TAB_ACHIEVEMENTS && tabs[i] != PD_TAB_NUZLOCKE);
    }
    assert(pd_ui_back(&ui));
    // HUD's parts: SHINY HUNT's row only where the host keeps hunts; its tap hides the HUD's count (hudHidden's bit).
    {
        const bool wasHunt = host.huntSupported;
        host.huntSupported = false;
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        ui.overlay = PD_OVERLAY_HUD; // HUD's row opens it (pd_ui.c); the list is scrolled past it here
        assert(pd_ui_tab_menu_count(&ui) == 4 + PD_HUD_HUNT);
        ui_toggle_act(&ui, 4 + PD_HUD_HUNT); // past the list: nothing
        assert(!(settings.hudHidden >> PD_HUD_HUNT & 1));
        host.huntSupported = true;
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        assert(pd_ui_tab_menu_count(&ui) == 4 + PD_HUD_HUNT + 1);
        // HEAL's after it, where the game has the POKéMON CENTER's heal: off until it's turned on, and kept off by a
        // settings file from before it (its own key).
        host.healPartySupported = true;
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        assert(pd_ui_tab_menu_count(&ui) == 4 + PD_HUD_PARTS);
        ui_toggle_act(&ui, 4 + PD_HUD_HUNT + 1);
        assert(!(settings.hudHidden >> PD_HUD_HEAL & 1) && pd_ui_take_action(&ui) == PD_ACTION_SETTINGS_CHANGED);
        ui_toggle_act(&ui, 4 + PD_HUD_HUNT + 1);
        assert(settings.hudHidden >> PD_HUD_HEAL & 1 && pd_ui_take_action(&ui) == PD_ACTION_SETTINGS_CHANGED);
        host.healPartySupported = false;
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        if (getenv("PD_SHOT_DIR")) shot(&canvas, "hud-parts.ppm");
        ui_toggle_act(&ui, 4 + PD_HUD_HUNT);
        assert(settings.hudHidden >> PD_HUD_HUNT & 1);
        assert(pd_ui_take_action(&ui) == PD_ACTION_SETTINGS_CHANGED);
        settings.hudHidden &= ~(1 << PD_HUD_HUNT);
        host.huntSupported = wasHunt;
        assert(pd_ui_back(&ui));
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    }
    assert(pd_ui_settings_control(&ui, -20, false) && ui.settingsScroll == 0);

    // The full page's rail: LEFT from the rows takes the cursor onto the group tabs, DOWN moves it, A opens that
    // group on its first setting, RIGHT goes back to the rows.
    host.fullSettings = true;
    host.hasCoreRows = true;
    ui.settingsNavId = -1;
    ui.settingsRail = -1;
    ui.settingsScroll = 0;
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    assert(ui.settingsNavId >= 0);
    assert(pd_ui_settings_rail_control(&ui, -1, 0, false));
    assert(ui.settingsRail >= 0);
    int rail = ui.settingsRail;
    assert(pd_ui_settings_rail_control(&ui, 0, 0, false)); // an idle frame keeps it, the rows don't take it back
    assert(ui.settingsRail == rail);
    assert(pd_ui_settings_rail_control(&ui, 0, 1, false));
    assert(ui.settingsRail == rail + 1);
    assert(pd_ui_settings_rail_control(&ui, 0, 0, true));
    assert(ui.settingsRail < 0);
    assert(ui.settingsNavId == HIT_SETTING + SETTING_VOLUME && ui.settingsScroll > 0);
    assert(pd_ui_settings_rail_control(&ui, -1, 0, false));
    assert(pd_ui_settings_rail_control(&ui, 1, 0, false) && ui.settingsRail < 0);

    // The desktop cores' COMPANION group: FOE IVS flips in place, BATTLE VIEW opens the app's three-way pick-list, and
    // the two popup rows ask the host to flip its own switches.
    host.lastBallSupported = true; // LAST BALL sits between ONE-TAP MOVES and BATTLE STYLE on a host that has it
    ui.settingsNavId = HIT_SETTING + SETTING_BATTLE_INFO;
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    for (int n = 0; ui.settingsNavId != HIT_SETTING + SETTING_FOE_IVS && n < 40; n++)
        assert(pd_ui_settings_control(&ui, 1, false));
    assert(ui.settingsNavId == HIT_SETTING + SETTING_FOE_IVS);
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    assert(has(&ui, ui.settingsNavId) && !settings.showFoeIvs);
    tap(&ui, HIT_SETTING + SETTING_FOE_IVS);
    assert(settings.showFoeIvs);
    assert(pd_ui_take_action(&ui) == PD_ACTION_SETTINGS_CHANGED);
    for (int n = 0; n < 12 && ui.settingsNavId != HIT_SETTING + SETTING_BATTLE_VIEW; n++)
        assert(pd_ui_settings_control(&ui, -1, false));
    assert(ui.settingsNavId == HIT_SETTING + SETTING_BATTLE_VIEW);
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    tap(&ui, HIT_SETTING + SETTING_BATTLE_VIEW);
    assert(ui.overlay == PD_OVERLAY_PICK_BATTLE_VIEW);
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    tap(&ui, HIT_OPTION + 2);
    assert(ui.overlay == PD_OVERLAY_NONE && settings.battleView == 2);
    assert(pd_ui_take_action(&ui) == PD_ACTION_SETTINGS_CHANGED);
    // GAME CLOCK: N/A until the host moves the game's clock, then the app's four-way pick-list.
    host.gameClockSupported = true;
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    for (int n = 0; ui.settingsNavId != HIT_SETTING + SETTING_GAME_CLOCK && n < 120; n++)
        if (!pd_ui_settings_control(&ui, -1, false)) break; // it sits in GAMEPLAY, above the COMPANION rows
    assert(ui.settingsNavId == HIT_SETTING + SETTING_GAME_CLOCK);
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    if (getenv("PD_SHOT_DIR")) shot(&canvas, "game-clock-row.ppm");
    tap(&ui, HIT_SETTING + SETTING_GAME_CLOCK);
    assert(ui.overlay == PD_OVERLAY_PICK_GAME_CLOCK);
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    if (getenv("PD_SHOT_DIR")) shot(&canvas, "game-clock-pick.ppm");
    tap(&ui, HIT_OPTION + 3);
    assert(ui.overlay == PD_OVERLAY_NONE && settings.gameClock == 3);
    assert(pd_ui_take_action(&ui) == PD_ACTION_SETTINGS_CHANGED);
    host.gameClockSupported = false;
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    assert(!has(&ui, HIT_SETTING + SETTING_GAME_CLOCK)); // greyed N/A: no tap
    // FF MUSIC: ON / OFF's two values flip in place; with the host's STEADY, the app's three-way pick-list.
    {
        const bool offWas = settings.ffMusicOff, steadyWas = settings.ffMusicSteady;
        settings.ffMusicOff = false;
        settings.ffMusicSteady = true;
        const int scrollWas = ui.settingsScroll;
        tap(&ui, HIT_SETTINGS_GROUP + 1); // FF / SPEED
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        for (int n = 0; ui.settingsNavId != HIT_SETTING + SETTING_FF_MUSIC && n < 20; n++) {
            if (!pd_ui_settings_control(&ui, 1, false)) break;
            pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        }
        assert(ui.settingsNavId == HIT_SETTING + SETTING_FF_MUSIC);
        tap(&ui, HIT_SETTING + SETTING_FF_MUSIC);
        assert(ui.overlay == PD_OVERLAY_NONE && settings.ffMusicOff);
        assert(pd_ui_take_action(&ui) == PD_ACTION_SETTINGS_CHANGED);
        host.ffSteadySupported = true;
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        tap(&ui, HIT_SETTING + SETTING_FF_MUSIC);
        assert(ui.overlay == PD_OVERLAY_PICK_FF_MUSIC);
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        if (getenv("PD_SHOT_DIR")) shot(&canvas, "ff-music-pick.ppm");
        tap(&ui, HIT_OPTION + 0); // STEADY
        assert(ui.overlay == PD_OVERLAY_NONE && !settings.ffMusicOff && settings.ffMusicSteady);
        assert(pd_ui_take_action(&ui) == PD_ACTION_SETTINGS_CHANGED);
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        tap(&ui, HIT_SETTING + SETTING_FF_MUSIC);
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        tap(&ui, HIT_OPTION + 1); // SPED-UP
        assert(!settings.ffMusicOff && !settings.ffMusicSteady);
        assert(pd_ui_take_action(&ui) == PD_ACTION_SETTINGS_CHANGED);
        // MAP OPENS ON / MAP ITEMS: in COMPANION where the host draws AREA maps.
        host.areaMapSupported = true;
        tap(&ui, HIT_SETTINGS_GROUP + 6); // COMPANION
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        for (int n = 0; ui.settingsNavId != HIT_SETTING + SETTING_MAP_OPENS_ON && n < 20; n++) {
            if (!pd_ui_settings_control(&ui, 1, false)) break;
            pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        }
        assert(ui.settingsNavId == HIT_SETTING + SETTING_MAP_OPENS_ON);
        tap(&ui, HIT_SETTING + SETTING_MAP_OPENS_ON);
        assert(ui.overlay == PD_OVERLAY_PICK_MAP_OPENS);
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        tap(&ui, HIT_OPTION + 2); // REGION MAP
        assert(ui.overlay == PD_OVERLAY_NONE && settings.mapOpensOn == 2);
        assert(pd_ui_take_action(&ui) == PD_ACTION_SETTINGS_CHANGED);
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        assert(!settings.mapItems);
        pd_ui_settings_control(&ui, 1, false);
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        assert(ui.settingsNavId == HIT_SETTING + SETTING_MAP_ITEMS);
        tap(&ui, HIT_SETTING + SETTING_MAP_ITEMS);
        assert(settings.mapItems && pd_ui_take_action(&ui) == PD_ACTION_SETTINGS_CHANGED);
        settings.mapOpensOn = 0;
        settings.mapItems = false;
        host.areaMapSupported = false;
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        assert(!has(&ui, HIT_SETTING + SETTING_MAP_OPENS_ON));
        // DAY AND NIGHT (MAKEOVER): only where the host tints the game; a tap flips it.
        assert(!has(&ui, HIT_SETTING + SETTING_DAY_NIGHT));
        host.dayNightSupported = true;
        tap(&ui, HIT_SETTINGS_GROUP + 0);
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        assert(has(&ui, HIT_SETTING + SETTING_DAY_NIGHT));
        tap(&ui, HIT_SETTING + SETTING_DAY_NIGHT);
        assert(settings.dayNight && pd_ui_take_action(&ui) == PD_ACTION_SETTINGS_CHANGED);
        settings.dayNight = false;
        host.dayNightSupported = false;
        // FOLLOWER (MAKEOVER): N/A until a hack's following Pokémon are kept, then a tap flips it.
        host.followerSupported = true;
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        assert(!has(&ui, HIT_SETTING + SETTING_FOLLOWER));
        host.followerReady = true;
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        assert(has(&ui, HIT_SETTING + SETTING_FOLLOWER));
        tap(&ui, HIT_SETTING + SETTING_FOLLOWER);
        assert(settings.follower && pd_ui_take_action(&ui) == PD_ACTION_SETTINGS_CHANGED);
        settings.follower = false;
        host.followerSupported = host.followerReady = false;
        // SETTINGS FOR (per-game settings): first in GAME; THIS GAME lists only the rows a game can keep its own value
        // of, RESET THIS GAME once it has some.
        host.perGameSettings = true;
        tap(&ui, HIT_SETTINGS_GROUP + 0);
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        assert(has(&ui, HIT_SETTING + SETTING_SETTINGS_FOR) && !has(&ui, HIT_SETTING + SETTING_RESET_GAME));
        tap(&ui, HIT_SETTING + SETTING_SETTINGS_FOR);
        assert(pd_ui_take_action(&ui) == PD_ACTION_SETTINGS_SCOPE);
        host.settingsThisGame = true;
        host.gameKeys = " ff reusabletms ";
        ui.settingsScroll = 0;
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        assert(has(&ui, HIT_SETTING + SETTING_RESET_GAME) && has(&ui, HIT_SETTING + SETTING_FF));
        for (int n = 0; n < 40; n++) { // walk the whole list: never a row a game can't keep its own value of
            assert(!has(&ui, HIT_SETTING + SETTING_THEME) && !has(&ui, HIT_SETTING + SETTING_VOLUME) &&
                   !has(&ui, HIT_SETTING + SETTING_LANGUAGE) && !has(&ui, HIT_SETTING + SETTING_TAB_BAR));
            if (!pd_ui_settings_control(&ui, 1, false)) break;
            pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        }
        tap(&ui, HIT_SETTINGS_GROUP + 0);
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        tap(&ui, HIT_SETTING + SETTING_RESET_GAME);
        assert(pd_ui_take_action(&ui) == PD_ACTION_SETTINGS_RESET_GAME);
        shot(&canvas, "settings_this_game");
        host.perGameSettings = host.settingsThisGame = false;
        host.gameKeys = NULL;
        host.ffSteadySupported = false;
        settings.ffMusicOff = offWas;
        settings.ffMusicSteady = steadyWas;
        ui.settingsScroll = scrollWas;
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    }
    // EXPAND MENUS: under AUTO ZOOM IN's screens while EXPAND is on, ON / OFF in place.
    {
        const int aspectWas = settings.aspect;
        host.hasExpand = host.expandGame = host.hasZoomScenes = host.expandMenusSupported = true;
        settings.aspect = PD_ASPECT_EXPAND;
        ui.settingsNavId = HIT_SETTING + SETTING_BATTLE_VIEW; // COMPANION: SCREEN is above it
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        for (int n = 0; ui.settingsNavId != HIT_SETTING + SETTING_EXPAND_MENUS && n < 120; n++) {
            if (!pd_ui_settings_control(&ui, -1, false)) break;
            pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        }
        assert(ui.settingsNavId == HIT_SETTING + SETTING_EXPAND_MENUS && !settings.expandMenus);
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        if (getenv("PD_SHOT_DIR")) shot(&canvas, "expand-menus-row.ppm");
        tap(&ui, HIT_SETTING + SETTING_EXPAND_MENUS);
        assert(settings.expandMenus && pd_ui_take_action(&ui) == PD_ACTION_SETTINGS_CHANGED);
        settings.aspect = PD_ASPECT_ORIGINAL;
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        assert(!has(&ui, HIT_SETTING + SETTING_EXPAND_MENUS)); // nothing to widen without EXPAND
        settings.aspect = aspectWas;
        settings.expandMenus = false;
        host.hasExpand = host.expandGame = host.hasZoomScenes = host.expandMenusSupported = false;
    }
    // SIDE BARS: a pick-list of DEFAULT, BLACK and MY PICTURES, under the screen's rows, EXPAND or not.
    {
        host.sideBarsSupported = true;
        ui.settingsNavId = HIT_SETTING + SETTING_BATTLE_VIEW; // COMPANION: SCREEN is above it
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        for (int n = 0; ui.settingsNavId != HIT_SETTING + SETTING_SIDE_BARS && n < 120; n++) {
            if (!pd_ui_settings_control(&ui, -1, false)) break;
            pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        }
        assert(ui.settingsNavId == HIT_SETTING + SETTING_SIDE_BARS && settings.sideBars == 0);
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        if (getenv("PD_SHOT_DIR")) shot(&canvas, "side-bars-row.ppm");
        tap(&ui, HIT_SETTING + SETTING_SIDE_BARS);
        assert(ui.overlay == PD_OVERLAY_PICK_SIDE_BARS);
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        if (getenv("PD_SHOT_DIR")) shot(&canvas, "side-bars-pick.ppm");
        tap(&ui, HIT_OPTION + 2);
        assert(ui.overlay == PD_OVERLAY_NONE && settings.sideBars == 2);
        assert(pd_ui_take_action(&ui) == PD_ACTION_SETTINGS_CHANGED);
        host.sideBarsSupported = false;
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        assert(!has(&ui, HIT_SETTING + SETTING_SIDE_BARS)); // a host that doesn't draw them: no row
        settings.sideBars = 0;
    }
    // A host that paces GAME SPEED and SCENE SPEEDS (pokedaisy-linux) shows them beside REWIND.
    {
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        assert(has(&ui, HIT_SETTING + SETTING_REWIND) || ui.settingsScroll > 0);
        const bool fieldWas = host.fieldSupported;
        host.hasSceneSpeeds = true;
        host.fieldSupported = true;
        ui.settingsNavId = HIT_SETTING + SETTING_REWIND;
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        for (int n = 0; ui.settingsNavId != HIT_SETTING + SETTING_SCENE + PD_SCENE_BATTLE && n < 20; n++) {
            if (!pd_ui_settings_control(&ui, 1, false)) break;
            pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        }
        assert(ui.settingsNavId == HIT_SETTING + SETTING_SCENE + PD_SCENE_BATTLE);
        if (getenv("PD_SHOT_DIR")) shot(&canvas, "scene-speeds.ppm");
        tap(&ui, HIT_SETTING + SETTING_SCENE + PD_SCENE_BATTLE);
        assert(ui.overlay == PD_OVERLAY_PICK_SCENE);
        pd_ui_draw(&ui, &canvas, &game, &snap, &host);
        tap(&ui, HIT_OPTION + 3);
        assert(ui.overlay == PD_OVERLAY_NONE && settings.sceneSpeed[PD_SCENE_BATTLE] == 3);
        assert(pd_ui_take_action(&ui) == PD_ACTION_SETTINGS_CHANGED);
        settings.sceneSpeed[PD_SCENE_BATTLE] = 0;
        host.hasSceneSpeeds = false;
        host.fieldSupported = fieldWas;
    }
    ui.settingsNavId = HIT_SETTING + SETTING_BATTLE_VIEW; // back where the COMPANION checks go on
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    host.hasRaPopups = true; host.raPopups = 1; host.raProgress = 0;
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    for (int n = 0; n < 20 && ui.settingsNavId != HIT_SETTING + SETTING_RA_POPUPS; n++)
        assert(pd_ui_settings_control(&ui, 1, false));
    assert(ui.settingsNavId == HIT_SETTING + SETTING_RA_POPUPS);
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    tap(&ui, HIT_SETTING + SETTING_RA_POPUPS);
    assert(ui.action == PD_ACTION_RA_POPUPS && ui.actionSlot == 0);
    assert(pd_ui_take_action(&ui) == PD_ACTION_RA_POPUPS);
    assert(pd_ui_settings_control(&ui, 1, false) && ui.settingsNavId == HIT_SETTING + SETTING_RA_PROGRESS);
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    tap(&ui, HIT_SETTING + SETTING_RA_PROGRESS);
    assert(ui.action == PD_ACTION_RA_POPUPS && ui.actionSlot == 1);
    assert(pd_ui_take_action(&ui) == PD_ACTION_RA_POPUPS);

    // APP's RESUME GAMES and TIPS are the host's own when it says so; the three links ask it to open each page.
    host.hasAppPrefs = host.hasLinks = true;
    settings.autoResume = settings.tips = true;
    // The row list is built by the draw: it gains RESUME / TIPS and the links first.
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    // Walk down from the popup rows to APP on the list itself: that moves its scroll with the cursor.
    for (int n = 0; n < 40 && ui.settingsNavId != HIT_SETTING + SETTING_RESUME; n++)
        assert(pd_ui_settings_control(&ui, 1, false));
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    assert(ui.settingsNavId == HIT_SETTING + SETTING_RESUME && has(&ui, ui.settingsNavId));
    tap(&ui, HIT_SETTING + SETTING_RESUME);
    assert(!settings.autoResume && pd_ui_take_action(&ui) == PD_ACTION_SETTINGS_CHANGED);
    for (int n = 0; n < 8 && ui.settingsNavId != HIT_SETTING + SETTING_TIPS; n++)
        assert(pd_ui_settings_control(&ui, 1, false));
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    tap(&ui, HIT_SETTING + SETTING_TIPS);
    assert(!settings.tips && pd_ui_take_action(&ui) == PD_ACTION_SETTINGS_CHANGED);
    for (int n = 0; n < 8 && ui.settingsNavId != HIT_SETTING + SETTING_DISCORD; n++)
        assert(pd_ui_settings_control(&ui, 1, false));
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    tap(&ui, HIT_SETTING + SETTING_DISCORD);
    assert(pd_ui_take_action(&ui) == PD_ACTION_OPEN_DISCORD);
    for (int n = 0; n < 8 && ui.settingsNavId != HIT_SETTING + SETTING_BUG_REPORT; n++)
        assert(pd_ui_settings_control(&ui, 1, false));
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    tap(&ui, HIT_SETTING + SETTING_BUG_REPORT);
    assert(pd_ui_take_action(&ui) == PD_ACTION_OPEN_BUG_REPORT);
    for (int n = 0; n < 8 && ui.settingsNavId != HIT_SETTING + SETTING_HELP; n++)
        assert(pd_ui_settings_control(&ui, 1, false));
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    tap(&ui, HIT_SETTING + SETTING_HELP);
    assert(pd_ui_take_action(&ui) == PD_ACTION_OPEN_HELP);
    host.hasAppPrefs = host.hasLinks = false;

    int button = -1;
    assert(pd_ui_map_control(&button, 2, 1, 0, false, false, false) == PD_MAP_MOVE);
    assert(pd_ui_map_control(&button, 2, 0, 0, false, true, false) == PD_MAP_IDLE && button == 0);
    assert(pd_ui_map_control(&button, 2, 1, 0, false, false, false) == PD_MAP_IDLE && button == 1);
    assert(pd_ui_map_control(&button, 2, 0, 0, true, false, false) == PD_MAP_CHOOSE);
    assert(pd_ui_map_control(&button, 2, 0, -1, false, false, false) == PD_MAP_IDLE && button == -1);
    assert(pd_ui_map_control(&button, 2, 0, 0, false, false, true) == PD_MAP_OPEN_PLACES);
}

// The battle tab at the DS companion's 320x240: FOE IVS draws the foe's IVs even where the game's battle read has no
// ability, item or stats, and the foe's WEAK TO / RESISTS / IMMUNE TO all stay on the page (RESISTS and IMMUNE TO were
// clipped off it, and no IV row was drawn at all).
static bool painted(const uint32_t* px, int count, uint32_t color) {
    for (int i = 0; i < count; i++) if (px[i] == color) return true;
    return false;
}

static void test_battle_foe_details(void) {
    static uint32_t shot[320 * 240];
    struct pd_canvas c;
    pd_canvas_init(&c, 320, 240, shot);
    const struct pd_game game = {0};
    struct pd_settings settings = {0};
    settings.showFoeIvs = true;
    struct pd_snapshot snap = {0};
    snap.valid = snap.inBattle = true;
    snap.foeActive = 0;
    snap.foeCount = 1;
    snap.battlers[PD_POS_PLAYER_LEFT] = (struct pd_battle_mon) {
        .species = 1, .level = 20, .hp = 40, .maxHp = 50, .type1 = 0, .type2 = PD_TYPE_NONE,
        .moves = {33, 0, 0, 0}, .pp = {20, 0, 0, 0},
    };
    // NORMAL / FLYING, whatever the game's chart does with it.
    snap.battlers[PD_POS_OPPONENT_LEFT] = (struct pd_battle_mon) {
        .species = 16, .level = 4, .hp = 18, .maxHp = 18, .type1 = 0, .type2 = 2,
        .moves = {33, 81, 0, 0}, .pp = {35, 40, 0, 0},
        .hasIvs = true, .ivs = {20, 15, 31, 8, 25, 12},
    };
    struct pd_ui ui;
    pd_ui_init(&ui, &settings);
    ui.tab = PD_TAB_BATTLE;
    ui.battleInfoOpen = true;
    ui.foeIvsSetting = true;
    ui.foeDetails = true;
    // What the chart makes of NORMAL / FLYING: a type it resists and one it's immune to.
    int resisted = -1, immune = -1;
    for (int t = 0; t < pd_type_count(&game); t++) {
        const int pct = pd_type_multiplier_pct(&game, t, 0, 2);
        if (resisted < 0 && pct > 0 && pct < 100) resisted = t;
        if (immune < 0 && pct == 0) immune = t;
    }
    assert(resisted >= 0 && immune >= 0);
    memset(shot, 0, sizeof shot);
    ui_battle_tab(&ui, &c, &game, &snap);
    assert(has(&ui, HIT_FOE_DETAILS));
    assert(painted(shot, c.w * c.h, ui_type_color(resisted)));
    assert(painted(shot, c.w * c.h, ui_type_color(immune)));  // the last section, past where the page used to stop
    static uint32_t withoutIvs[320 * 240];
    memcpy(withoutIvs, shot, sizeof shot);
    settings.showFoeIvs = false;
    memset(shot, 0, sizeof shot);
    ui_battle_tab(&ui, &c, &game, &snap);
    assert(memcmp(withoutIvs, shot, sizeof shot));           // the IV row is the difference
    assert(painted(shot, c.w * c.h, ui_type_color(immune)));  // and the matchups still fit without it
    puts("PASS battle FOE DETAILS at 320x240: FOE IVS row, every matchup section on the page");
    // SPOILERS on HIDE: the foe page drops its facts and moves but keeps every matchup; a trainer's POKéMON still in its
    // ball can't be opened.
    pd_spoil_reset();
    pd_spoil.choice = PD_SPOIL_HIDE;
    memset(shot, 0, sizeof shot);
    ui_battle_tab(&ui, &c, &game, &snap);
    assert(memcmp(withoutIvs, shot, sizeof shot));
    assert(painted(shot, c.w * c.h, ui_type_color(immune)));
    snap.isTrainer = true;
    snap.foeCount = 2;
    snap.foes[0].species = 16;
    snap.foes[0].level = 4;
    snap.foes[1].species = 19;
    snap.foes[1].level = 5;
    ui.foeDetails = false;
    ui_battle_tab(&ui, &c, &game, &snap);
    assert(has(&ui, HIT_FOE_SLOT) && !has(&ui, HIT_FOE_SLOT + 1));
    pd_spoil.choice = PD_SPOIL_SHOW;
    ui_battle_tab(&ui, &c, &game, &snap);
    assert(has(&ui, HIT_FOE_SLOT + 1));
    snap.isTrainer = false;
    snap.foeCount = 1;
    ui.foeDetails = true;
    // The check itself: moves ahead of the best one the player has, what's read and shown, kept in the host's file.
    pd_spoil_reset();
    pd_spoil.choice = PD_SPOIL_HIDE;
    struct pd_snapshot party = {0};
    party.valid = true;
    party.partyCount = 1;
    party.party[0].species = 277;
    party.party[0].level = 12;
    assert(!pd_spoil_sample(&party, NULL)); // a save with one POKéMON that already answered isn't asked
    assert(pd_spoil_known_level(277) == 12 && !pd_spoil_move_ahead(277, 11, 71) && pd_spoil_move_ahead(277, 16, 72));
    assert(!pd_spoil_move_ahead(277, 1, 1) && pd_spoil_move_ahead(300, 0, 5)); // on evolving: none of it yet
    pd_spoil_reveal_move(277, 16, 72);
    pd_spoil_reveal_mon(280);
    assert(!pd_spoil_move_ahead(277, 16, 72) && pd_spoil_mon_shown(280) && pd_spoil.dirty);
    static char kept[65536];
    pd_spoil_text(kept, sizeof kept);
    pd_spoil_parse(kept);
    assert(pd_spoil_hiding() && pd_spoil_mon_shown(280) && !pd_spoil_move_ahead(277, 16, 72) && !pd_spoil.dirty);
    assert(pd_spoil_seen(&game, &(struct pd_snapshot) {0}, 277)); // read in the party
    pd_spoil_reset();
    assert(!pd_spoil_hiding() && !pd_spoil_move_ahead(277, 50, 72));
    // A save that never answered: asked once it's been in the game a moment, while it's early; never twice a run.
    party.mapsec = 1;
    assert(!pd_spoil_sample(&party, NULL) && !pd_spoil_sample(&party, NULL) && pd_spoil_sample(&party, NULL));
    assert(pd_spoil.asking && !pd_spoil_sample(&party, NULL) && !pd_spoil_page_opened());
    pd_spoil_reset();
    puts("PASS SPOILERS: a foe's facts and unsent POKéMON hidden, moves ahead, reveals kept in the host's file, the question");
    // UNDO TURN: its square in the INFO / SUGGESTIONS bar once the host has a turn to go back to; a tap asks the host.
    ui.undoTurns = 0;
    ui_battle_tab(&ui, &c, &game, &snap);
    assert(!has(&ui, HIT_BATTLE_UNDO));
    ui.undoTurns = 2;
    ui_battle_tab(&ui, &c, &game, &snap);
    assert(has(&ui, HIT_BATTLE_UNDO));
    tap(&ui, HIT_BATTLE_UNDO);
    assert(pd_ui_take_action(&ui) == PD_ACTION_UNDO_TURN);
    ui.battlePane = 1; // SUGGESTIONS keeps it too
    ui_battle_tab(&ui, &c, &game, &snap);
    assert(has(&ui, HIT_BATTLE_UNDO));
    puts("PASS battle UNDO TURN: the square with turns to go back, its tap asks the host");
}

// SHINY HUNT: the counter's rules (the app's HuntCounterTest), the file's round trip, loads held over a shiny, the tab.
static void test_hunt(void) {
    struct pd_hunt_counter c = {0};
    pd_hunt_counter_restart(&c);
    struct pd_hunt_mon foe = {25, 111, false, false};
    // ENCOUNTERS: a wild battle counts once, a trainer's never; a shiny foe is reported.
    assert(pd_hunt_counter_sample(&c, PD_HUNT_ENCOUNTERS, true, true, &foe, 1, NULL, 0).add == 1);
    assert(pd_hunt_counter_sample(&c, PD_HUNT_ENCOUNTERS, true, true, &foe, 1, NULL, 0).add == 0);
    pd_hunt_counter_sample(&c, PD_HUNT_ENCOUNTERS, false, true, NULL, 0, NULL, 0);
    foe.shiny = true;
    struct pd_hunt_step st = pd_hunt_counter_sample(&c, PD_HUNT_ENCOUNTERS, true, true, &foe, 1, NULL, 0);
    assert(st.add == 1 && st.shiny.species == 25);
    pd_hunt_counter_sample(&c, PD_HUNT_ENCOUNTERS, false, true, NULL, 0, NULL, 0);
    assert(pd_hunt_counter_sample(&c, PD_HUNT_ENCOUNTERS, true, false, &foe, 0, NULL, 0).add == 0);
    // RESETS: after a load the POKéMON that joins is the try; the same one again (a load too soon) isn't a new one.
    pd_hunt_counter_restart(&c);
    struct pd_hunt_mon party[2] = {{1, 10, false, false}, {152, 20, false, false}};
    pd_hunt_counter_sample(&c, PD_HUNT_RESETS, false, true, NULL, 0, party, 1);
    assert(pd_hunt_counter_sample(&c, PD_HUNT_RESETS, false, true, NULL, 0, party, 2).add == 0); // not armed yet
    assert(pd_hunt_counter_reset(&c) == 0);
    pd_hunt_counter_sample(&c, PD_HUNT_RESETS, false, true, NULL, 0, party, 1);
    assert(pd_hunt_counter_sample(&c, PD_HUNT_RESETS, false, true, NULL, 0, party, 2).add == 1);
    pd_hunt_counter_reset(&c);
    pd_hunt_counter_sample(&c, PD_HUNT_RESETS, false, true, NULL, 0, party, 1);
    st = pd_hunt_counter_sample(&c, PD_HUNT_RESETS, false, true, NULL, 0, party, 2);
    assert(st.add == 0 && st.repeat);
    // EGGS: an egg in the party that's no longer one.
    pd_hunt_counter_restart(&c);
    struct pd_hunt_mon egg = {175, 30, true, false};
    pd_hunt_counter_sample(&c, PD_HUNT_EGGS, false, true, NULL, 0, &egg, 1);
    egg.egg = false;
    assert(pd_hunt_counter_sample(&c, PD_HUNT_EGGS, false, true, NULL, 0, &egg, 1).add == 1);
    // The odds: 1 in 8192 is about 50% by 5,678.
    assert(pd_hunt_count_for(0.5, 8192) == 5678);
    // The file: the app's HuntLog text, read back the same.
    pd_hunts_reset();
    pd_hunts.gameOdds = 8192;
    pd_hunt_new(PD_HUNT_RESETS, 0, "", 4096, 1000);
    pd_hunt_add(7);
    pd_hunt_hold(pd_hunt_active());
    pd_hunt_new(PD_HUNT_ENCOUNTERS, 25, "PIKACHU", 0, 2000);
    pd_hunt_add(3);
    static char one[8192], two[8192];
    pd_hunt_text(one, sizeof one);
    assert(!strncmp(one, "v1\n", 3));
    pd_hunts_reset();
    pd_hunt_parse(one);
    pd_hunt_text(two, sizeof two);
    assert(!strcmp(one, two) && pd_hunts.count == 2 && pd_hunt_active() && pd_hunt_active()->count == 3);
    // A shiny on screen holds LOAD STATE while its battle lasts, then a few seconds more.
    pd_hunt_shiny_shown(true, 0);
    assert(pd_hunt_load_held(PD_HUNT_HOLD_MS + 1));
    pd_hunts.shinyBattle = false;
    assert(pd_hunt_load_held(1) && !pd_hunt_load_held(PD_HUNT_HOLD_MS + 1));
    // The game's own soft reset (its frame counter starting over) arms a RESETS hunt as a load does.
    pd_hunts_reset();
    pd_hunt_new(PD_HUNT_RESETS, 0, "", 0, 0);
    struct pd_game none = {0};
    struct pd_snapshot gift = {.valid = true, .partyCount = 1, .frame = 5000};
    gift.party[0].species = 1;
    gift.party[0].personality = 10;
    pd_hunt_sample(&none, &gift, true, 1000);
    gift.frame = 100;
    pd_hunt_sample(&none, &gift, true, 2000);
    gift.frame = 160;
    gift.partyCount = 2;
    gift.party[1].species = 152;
    gift.party[1].personality = 20;
    pd_hunt_sample(&none, &gift, true, 3000);
    assert(pd_hunt_active()->count == 1);
    // The tab: no hunt -> START A HUNT -> a method -> the counter, whose + counts.
    pd_hunts_reset();
    struct pd_settings settings = {.ffSpeed = 2};
    struct pd_ui ui;
    pd_ui_init(&ui, &settings);
    ui.tab = PD_TAB_HUNT;
    struct pd_snapshot snap = {.valid = true};
    struct pd_game game = {0};
    struct pd_host_info host = {.huntSupported = true};
    struct pd_canvas cv;
    pd_canvas_init(&cv, 320, 240, pixels);
    pd_ui_draw(&ui, &cv, &game, &snap, &host);
    assert(has(&ui, HIT_HUNT_START));
    tap(&ui, HIT_HUNT_START);
    pd_ui_draw(&ui, &cv, &game, &snap, &host);
    assert(has(&ui, HIT_HUNT_ROW + PD_HUNT_ENCOUNTERS));
    tap(&ui, HIT_HUNT_ROW + PD_HUNT_ENCOUNTERS);
    assert(pd_hunt_active() && pd_hunt_active()->method == PD_HUNT_ENCOUNTERS);
    pd_ui_draw(&ui, &cv, &game, &snap, &host);
    if (getenv("PD_SHOT_DIR")) shot(&cv, "hunt.ppm");
    tap(&ui, HIT_HUNT_PLUS);
    assert(pd_hunt_active()->count == 1);
    pd_ui_draw(&ui, &cv, &game, &snap, &host);
    tap(&ui, HIT_HUNT_OPTIONS);
    pd_ui_draw(&ui, &cv, &game, &snap, &host);
    if (getenv("PD_SHOT_DIR")) shot(&cv, "hunt-options.ppm");
    assert(has(&ui, HIT_HUNT_ROW + 1)); // TARGET
    assert(pd_ui_back(&ui) && ui.huntView == 0);
    pd_ui_draw(&ui, &cv, &game, &snap, &host);
    assert(has(&ui, HIT_HUNT_OPTIONS));
    pd_hunts_reset();
    puts("PASS SHINY HUNT: encounters, resets and eggs counted, the log read back, loads held, the tab");
}

// BATTLE COACH's numbers (the app's BattleNumbersTest / DamageRangeTest / WhatIfTest, worked out by hand with Gen 3's
// formula): POUND (40, Normal) stands in for the app's test move, SURF (95, Water), GROWL, EXPLOSION, QUICK ATTACK.
static struct pd_bn_mon bn_mon(int type, int hp, int maxHp, int speed, int move0, int move1, int move2) {
    struct pd_bn_mon m = {.level = 50, .hp = hp, .maxHp = maxHp, .type1 = type, .type2 = type, .hasStats = true,
                          .stats = {100, 100, speed, 100, 100}, .moves = {move0, move1, move2}, .pp = {10, 10, 10}};
    return m;
}
static void test_battle_numbers(void) {
    static struct pd_game bg; // retail's tables
    enum { NORMAL = 0, GHOST = 7, FIRE = 10, WATER = 11, POUND = 1, SURF = 57, GROWL = 45, EXPLOSION = 153, QUICK = 98 };
    struct pd_bn_range r;
    // Lv50, Attack = Defense = 100: ((22 * 40 * 100 / 100) / 50 + 2) = 19, x1.5 = 28 at the top, 23 at the bottom.
    struct pd_bn_mon you = bn_mon(NORMAL, 100, 100, 100, POUND, 0, 0), foe = bn_mon(NORMAL, 100, 100, 100, POUND, 0, 0);
    assert(pd_bn_damage(&bg, &you, &foe, POUND, &r) && r.hitsMin == 4 && r.hitsMax == 5 && r.maxPct == 28 && r.minPct == 23);
    foe.hp = 46;
    assert(pd_bn_damage(&bg, &you, &foe, POUND, &r) && r.hitsMin == 2 && r.hitsMax == 2);
    // Surf: ((22 * 95 * 120 / 100) / 50 + 2) = 52; x1.5 = 78; x2 = 156 at the top, 132 at the bottom, of 150 HP.
    struct pd_bn_mon surfer = bn_mon(WATER, 100, 100, 100, SURF, 0, 0), fire = bn_mon(FIRE, 150, 150, 100, POUND, 0, 0);
    surfer.stats[3] = 120;
    assert(pd_bn_damage(&bg, &surfer, &fire, SURF, &r) && r.minPct == 88 && r.maxPct == 104 && !r.knocksOut);
    fire.hp = 120;
    assert(pd_bn_damage(&bg, &surfer, &fire, SURF, &r) && r.knocksOut);
    // A status move does nothing it can work out; a Ghost takes nothing from a Normal hit.
    assert(!pd_bn_damage(&bg, &you, &foe, GROWL, &r));
    struct pd_bn_mon ghost = bn_mon(GHOST, 100, 100, 100, POUND, 0, 0);
    assert(pd_bn_damage(&bg, &you, &ghost, POUND, &r) && r.maxPct == 0);
    // Who moves first: Speed, its stage, paralysis.
    struct pd_bn_mon fast = bn_mon(NORMAL, 100, 100, 80, POUND, 0, 0), slow = bn_mon(NORMAL, 100, 100, 60, POUND, 0, 0);
    assert(pd_bn_turn_order(&fast, &slow) == PD_BN_YOU_FIRST);
    fast.stages[2] = -1; // 80 x 2 / 3 = 53
    assert(pd_bn_turn_order(&fast, &slow) == PD_BN_FOE_FIRST);
    fast.stages[2] = 0;
    fast.status = PD_BN_PAR; // 80 / 4 = 20
    assert(pd_bn_turn_order(&fast, &slow) == PD_BN_FOE_FIRST);
    fast.status = PD_BN_OK;
    slow.stats[2] = 80;
    assert(pd_bn_turn_order(&fast, &slow) == PD_BN_TIE);
    // BEST: Surf on a Fire foe; none with one damaging move; never a move that faints its user.
    struct pd_bn_mon three = bn_mon(NORMAL, 100, 100, 100, GROWL, POUND, SURF);
    struct pd_bn_mon fireFoe = bn_mon(FIRE, 100, 100, 100, POUND, 0, 0);
    assert(pd_bn_best_move(&bg, &three, &fireFoe) == 2);
    three.pp[2] = 0;
    assert(pd_bn_best_move(&bg, &three, &fireFoe) == -1);
    three.pp[2] = 10;
    three.moves[0] = EXPLOSION;
    assert(pd_bn_best_move(&bg, &three, &fireFoe) == 2);
    // How the turn ends: its 23-28 leaves 100 HP up, only high rolls faint at 25, any roll at 20.
    struct pd_bn_mon me = bn_mon(NORMAL, 100, 100, 100, POUND, 0, 0), it = bn_mon(NORMAL, 100, 100, 100, POUND, 0, 0);
    assert(pd_bn_move_outcome(&bg, &me, &it, 0, true) == PD_BN_OUT_SURVIVE);
    me.hp = 25;
    assert(pd_bn_move_outcome(&bg, &me, &it, 0, true) == PD_BN_OUT_MAY_FAINT);
    me.hp = 20;
    assert(pd_bn_move_outcome(&bg, &me, &it, 0, true) == PD_BN_OUT_FAINT);
    // Faster with the foe at 20 HP: KO first; slower: it hits first; QUICK ATTACK goes first even slower.
    it.hp = 20;
    me.stats[2] = 120;
    assert(pd_bn_move_outcome(&bg, &me, &it, 0, true) == PD_BN_OUT_KO_FIRST);
    assert(pd_bn_move_outcome(&bg, &me, &it, 0, false) == PD_BN_OUT_FAINT); // SPOILERS: the Speeds aren't counted
    me.stats[2] = 80;
    assert(pd_bn_move_outcome(&bg, &me, &it, 0, true) == PD_BN_OUT_FAINT);
    me.moves[0] = QUICK;
    assert(pd_bn_move_outcome(&bg, &me, &it, 0, true) == PD_BN_OUT_KO_FIRST);
    // The coach: Surf takes 108-128 of a Fire foe's 100 HP, its POUND 16-19 of yours (six hits); a speed tie, so not
    // KO NOW, but the race is yours.
    struct pd_bn_mon coachYou = bn_mon(WATER, 100, 100, 100, POUND, SURF, 0);
    struct pd_bn_plan plan = pd_bn_coach_plan(&bg, &coachYou, &fireFoe);
    assert(plan.valid && plan.slot == 1 && plan.verdict == PD_BN_WINS && plan.hits == 1 && plan.foeHits == 6 && plan.first == -1);
    // Faster: it knocks it out before it can move.
    coachYou.stats[2] = 120;
    assert(pd_bn_coach_plan(&bg, &coachYou, &fireFoe).verdict == PD_BN_KO_NOW);
    // At 10 HP against a faster foe: it beats you first; at a speed tie it's the rolls' call.
    coachYou.hp = 10;
    coachYou.stats[2] = 100;
    assert(pd_bn_coach_plan(&bg, &coachYou, &fireFoe).verdict == PD_BN_CLOSE);
    fireFoe.stats[2] = 120;
    assert(pd_bn_coach_plan(&bg, &coachYou, &fireFoe).verdict == PD_BN_LOSES);
    // The controls with BATTLE COACH on: the advice, the card over the moves, each move's result, the better switch-in.
    static uint32_t px[640 * 480];
    struct pd_settings settings = {.oneTapMoves = true, .battleCoach = true};
    struct pd_ui ui;
    pd_ui_init(&ui, &settings);
    ui.battleCoachAvailable = true;
    struct pd_snapshot snap = {.valid = true, .inBattle = true, .battleState = PD_BATTLE_ACTION, .partyCount = 2};
    snap.battlers[PD_POS_PLAYER_LEFT] = (struct pd_battle_mon) {
        .species = 7, .level = 30, .hp = 60, .maxHp = 80, .type1 = WATER, .type2 = WATER, .moves = {POUND, SURF, GROWL, QUICK},
        .pp = {30, 15, 40, 30}, .stats = {40, 50, 35, 45, 50}, .hasFacts = true,
    };
    snap.battlers[PD_POS_OPPONENT_LEFT] = (struct pd_battle_mon) {
        .species = 4, .level = 30, .hp = 70, .maxHp = 70, .type1 = FIRE, .type2 = FIRE, .moves = {POUND, 52}, .pp = {30, 25},
        .stats = {45, 40, 50, 50, 45}, .hasFacts = true,
    };
    snap.party[0] = (struct pd_mon) {.species = 7, .level = 30, .hp = 60, .maxHp = 80, .moves = {POUND, SURF, GROWL, QUICK}};
    snap.party[1] = (struct pd_mon) {.species = 8, .level = 34, .hp = 90, .maxHp = 90, .moves = {SURF, POUND}, .pp = {15, 30}};
    snap.party[1].stats.valid = true;
    for (int k = 0; k < 6; k++) snap.party[1].stats.values[k] = 70;
    struct ui_coach coach;
    ui_coach_numbers(&ui, &bg, &snap, &coach);
    assert(coach.on && coach.line[0] && coach.threat[0] && coach.out[1] != PD_BN_OUT_NONE);
    // Stages read as -6..+6 (0 = unchanged): the Speeds are the stats themselves, a lowered one less.
    assert(coach.speeds && coach.yours == 35 && coach.its == 50);
    snap.battlers[PD_POS_OPPONENT_LEFT].stages[3] = -1;
    ui_coach_numbers(&ui, &bg, &snap, &coach);
    assert(coach.its == 33);
    snap.battlers[PD_POS_OPPONENT_LEFT].stages[3] = 0;
    ui_game = &bg; // as pd_ui_draw sets it
    for (int size = 0; size < 2; size++) {
        struct pd_canvas cv;
        pd_canvas_init(&cv, size ? 640 : 320, size ? 480 : 240, px);
        memset(px, 0, sizeof px);
        ui.hitCount = 0;
        ui_battle_controls(&ui, &cv, &bg, &snap);
        assert(has(&ui, HIT_BATTLE_MOVE + 1) && has(&ui, HIT_BATTLE_POKEMON));
        if (getenv("PD_SHOT_DIR")) shot(&cv, size ? "coach-640.ppm" : "coach-320.ppm");
    }
    // GEN 5: the action page (the line on the red half), ONE-TAP MOVES (the strip over the plates, the line in the balls'
    // row) and the move list (the strip), each at both sizes.
    settings.battleGen5 = true;
    for (int page = 0; page < 3; page++) {
        settings.oneTapMoves = page == 1;
        ui.battleChoosingMove = page == 2;
        for (int size = 0; size < 2; size++) {
            struct pd_canvas cv;
            pd_canvas_init(&cv, size ? 640 : 320, size ? 480 : 240, px);
            memset(px, 0, sizeof px);
            ui.hitCount = 0;
            ui_battle_controls(&ui, &cv, &bg, &snap);
            assert(page == 0 ? has(&ui, HIT_BATTLE_FIGHT) : has(&ui, HIT_BATTLE_MOVE + 1));
            char name[32];
            snprintf(name, sizeof name, "coach5-%d-%d.ppm", page, size ? 640 : 320);
            if (getenv("PD_SHOT_DIR")) shot(&cv, name);
        }
    }
    settings.battleGen5 = false;
    settings.oneTapMoves = true;
    ui.battleChoosingMove = false;
    // Losing (a sliver of HP, slower) with a teammate that wins: the coach names it and POKéMON carries its icon.
    snprintf(snap.party[1].nickname, sizeof snap.party[1].nickname, "BUDDY");
    snap.battlers[PD_POS_PLAYER_LEFT].hp = snap.party[0].hp = 3;
    snap.battlers[PD_POS_PLAYER_LEFT].stats[2] = 20;
    ui_coach_numbers(&ui, &bg, &snap, &coach);
    if (getenv("PD_SHOT_DIR")) printf("switch %d: %s\n", coach.switchSlot, coach.line);
    assert(coach.switchSlot == 1 && strstr(coach.line, "BUDDY"));
    {
        struct pd_canvas cv;
        pd_canvas_init(&cv, 640, 480, px);
        memset(px, 0, sizeof px);
        ui.hitCount = 0;
        ui_battle_controls(&ui, &cv, &bg, &snap);
        if (getenv("PD_SHOT_DIR")) shot(&cv, "coach-switch.ppm");
    }
    snap.battlers[PD_POS_PLAYER_LEFT].hp = snap.party[0].hp = 60;
    snap.battlers[PD_POS_PLAYER_LEFT].stats[2] = 35;
    // SPOILERS on HIDE: no turn order, no results; the advice from your side only.
    pd_spoil_reset();
    pd_spoil.choice = PD_SPOIL_HIDE;
    ui_coach_numbers(&ui, &bg, &snap, &coach);
    assert(coach.on && coach.order == PD_BN_ORDER_UNKNOWN && !coach.threat[0] && coach.out[1] == PD_BN_OUT_NONE && !coach.speeds);
    pd_spoil_reset();
    settings.battleCoach = false;
    ui_coach_numbers(&ui, &bg, &snap, &coach);
    assert(!coach.on);
    puts("PASS BATTLE COACH numbers: damage, hits, turn order, BEST, the turn's outcome, the coach's plan, the controls");
}

// SHINY ODDS: the app's pick-list (NORMAL, then 1 IN 4096 .. 1 IN 128); a pick keeps its index.
static void test_shiny_odds_pick(void) {
    struct pd_settings settings;
    pd_settings_defaults(&settings);
    assert(settings.shinyOdds == 0);
    struct pd_ui ui;
    pd_ui_init(&ui, &settings);
    ui.tab = PD_TAB_SETTINGS;
    struct pd_game game = {0};
    struct pd_snapshot snap = {.valid = true};
    struct pd_host_info host = {.batteryPct = -1, .shinyOddsSupported = true};
    struct pd_canvas canvas;
    pd_canvas_init(&canvas, 320, 240, pixels);
    ui.overlay = PD_OVERLAY_PICK_SHINY_ODDS; // SHINY ODDS' row opens it (pd_ui.c); the row sits on QUALITY OF LIFE
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    for (int i = 0; i < PD_SHINY_ODDS_CHOICES; i++) assert(has(&ui, HIT_OPTION + i));
    assert(!has(&ui, HIT_OPTION + PD_SHINY_ODDS_CHOICES));
    if (getenv("PD_SHOT_DIR")) shot(&canvas, "shiny-odds.ppm");
    tap(&ui, HIT_OPTION + 3);
    assert(settings.shinyOdds == 3 && pd_shiny_odds[settings.shinyOdds] == 512 && ui.overlay == PD_OVERLAY_NONE);
    assert(pd_ui_take_action(&ui) == PD_ACTION_SETTINGS_CHANGED);
    puts("PASS SHINY ODDS: the pick-list's choices, a pick kept as its index");
}

// ALWAYS CATCH and EASY FISHING: the desktop cores' QUALITY OF LIFE rows; ALWAYS CATCH greyed in a Nuzlocke run.
static bool row_shown(struct pd_ui* ui, struct pd_canvas* c, struct pd_game* g, struct pd_snapshot* s, struct pd_host_info* h,
                      int id, bool picture) {
    for (int scroll = 0; scroll < 6000; scroll += 30) {
        ui->settingsScroll = scroll;
        pd_ui_draw(ui, c, g, s, h);
        if (has(ui, id)) {
            if (picture && getenv("PD_SHOT_DIR")) shot(c, "catch-fishing.ppm");
            return true;
        }
    }
    return false;
}
static void test_catch_fishing_rows(void) {
    struct pd_settings settings;
    pd_settings_defaults(&settings);
    assert(!settings.alwaysCatch && !settings.easyFishing);
    struct pd_ui ui;
    pd_ui_init(&ui, &settings);
    ui.tab = PD_TAB_SETTINGS;
    struct pd_game game = {0};
    struct pd_snapshot snap = {.valid = true};
    struct pd_host_info host = {.batteryPct = -1, .fullSettings = true, .hasCoreRows = true, .alwaysCatchSupported = true,
                                 .easyFishingSupported = true};
    struct pd_canvas canvas;
    pd_canvas_init(&canvas, 320, 240, pixels);
    assert(row_shown(&ui, &canvas, &game, &snap, &host, HIT_SETTING + SETTING_EASY_FISHING, false));
    assert(row_shown(&ui, &canvas, &game, &snap, &host, HIT_SETTING + SETTING_ALWAYS_CATCH, true));
    tap(&ui, HIT_SETTING + SETTING_ALWAYS_CATCH);
    assert(settings.alwaysCatch && pd_ui_take_action(&ui) == PD_ACTION_SETTINGS_CHANGED);
    host.nuzlockeOn = true; // a Nuzlocke run: the row says so and takes no tap
    assert(!row_shown(&ui, &canvas, &game, &snap, &host, HIT_SETTING + SETTING_ALWAYS_CATCH, false));
    host.nuzlockeOn = false;
    host.alwaysCatchSupported = host.easyFishingSupported = false; // a game without the code: N/A
    assert(!row_shown(&ui, &canvas, &game, &snap, &host, HIT_SETTING + SETTING_EASY_FISHING, false));
    puts("PASS ALWAYS CATCH / EASY FISHING: the rows, a tap, OFF IN A NUZLOCKE RUN, N/A without the code");
}

// WHICH GAME IS THIS?: an unknown build's options by its header code, a pick, the page, PLAYS AS and NONE OF THESE.
static int options_for(const char* code, size_t size, const struct pd_candidate** out, struct pd_game* g) {
    uint8_t header[0xC0] = {0};
    memcpy(header + 0xAC, code, 4);
    pd_game_detect(g, header, size);
    return pd_game_candidates(g, out, PD_GAME_OPTIONS_MAX);
}
static void test_game_picker(void) {
    const struct pd_candidate* k[PD_GAME_OPTIONS_MAX];
    struct pd_game game;
    int n = options_for("BPEE", 0x2000000, k, &game);
    assert(game.pickable && !game.cfg && n > 20 && !strcmp(k[0]->id, "EMERALD"));
    for (int i = 0; i < n; i++) assert(strcmp(k[i]->id, "FIRERED_REV1") && strcmp(k[i]->id, "RUBY"));
    n = options_for("BPRE", 0x2000000, k, &game);
    assert(n > 20 && !strcmp(k[0]->id, "FIRERED_REV1"));
    n = options_for("AXVE", 0x2000000, k, &game);
    assert(n == 4 && !strcmp(k[0]->id, "RUBY") && !strcmp(k[1]->id, "SAPPHIRE") && !strcmp(k[2]->id, "LIGHT_PLATINUM") &&
           !strcmp(k[3]->id, "LIGHT_PLATINUM_B")); // Ruby's two, then the hack's two releases, as the app offers them
    n = options_for("PUVV", 0x1000000, k, &game);
    assert(n == 1 && !strcmp(k[0]->id, "ULTRA_VIOLET"));
    assert(options_for("BPEE", 0x1000000, k, &game) == 0); // retail's own size: identify decides (a known hash or a hack)
    assert(options_for("AXVE", 0x1000000, k, &game) == 0); // retail Ruby
    n = options_for("BPEE", 0x2000000, k, &game);
    pd_game_use(&game, pd_candidate_by_id("RUBY")); // not one of its options: nothing changes
    assert(!game.cfg && !game.picked);
    pd_game_use(&game, k[0]);
    assert(game.cfg && game.picked == k[0] && game.guessed && !game.unsupported && game.kind == PD_GAME_EMERALD &&
           !strcmp(game.title, "Pokémon Emerald"));

    // The page in the tab area, a pick, PLAYS AS's overlay, NONE OF THESE.
    struct pd_settings settings;
    pd_settings_defaults(&settings);
    struct pd_ui ui;
    pd_ui_init(&ui, &settings);
    ui.tab = PD_TAB_PARTY;
    struct pd_game unknown;
    options_for("BPEE", 0x2000000, k, &unknown);
    static const char* names[] = {"Pokémon Emerald", "Pokémon Lazarus", "Emerald Rogue"};
    static const bool likely[] = {true, false, true};
    struct pd_host_info host = {.batteryPct = -1, .gameOptions = names, .gameLikely = likely, .gameOptionCount = 3,
                                .gameOptionCurrent = -1};
    struct pd_snapshot snap = {0};
    struct pd_canvas canvas;
    pd_canvas_init(&canvas, 320, 240, pixels);
    pd_ui_draw(&ui, &canvas, &unknown, &snap, &host);
    if (getenv("PD_SHOT_DIR")) shot(&canvas, "game-picker.ppm");
    assert(ui.pickerShown && has(&ui, HIT_GAME_OPTION + 2) && has(&ui, HIT_GAME_NONE));
    tap(&ui, HIT_GAME_OPTION + 1);
    assert(pd_ui_take_action(&ui) == PD_ACTION_GAME_PICK && ui.gamePick == 1);
    pd_ui_draw(&ui, &canvas, &unknown, &snap, &host);
    tap(&ui, HIT_GAME_NONE);
    assert(pd_ui_take_action(&ui) == PD_ACTION_GAME_PICK && ui.gamePick == -1);
    host.gamePickDeclined = true; // NONE OF THESE: NOT SUPPORTED again, the picker from PLAYS AS
    pd_ui_draw(&ui, &canvas, &unknown, &snap, &host);
    assert(!ui.pickerShown && !has(&ui, HIT_GAME_OPTION));
    ui.tab = PD_TAB_SETTINGS;
    host.gameOptionCurrent = 2;
    pd_ui_draw(&ui, &canvas, &unknown, &snap, &host);
    assert(has(&ui, HIT_SETTING + SETTING_PLAYS_AS));
    tap(&ui, HIT_SETTING + SETTING_PLAYS_AS);
    assert(ui.overlay == PD_OVERLAY_PICK_GAME);
    pd_ui_draw(&ui, &canvas, &unknown, &snap, &host);
    if (getenv("PD_SHOT_DIR")) shot(&canvas, "game-picker-overlay.ppm");
    tap(&ui, HIT_GAME_OPTION);
    assert(pd_ui_take_action(&ui) == PD_ACTION_GAME_PICK && ui.gamePick == 0 && ui.overlay == PD_OVERLAY_NONE);

    // WRONG GAME? (the host opens it): BACK keeps the pick, PICK AGAIN opens the picker, the suggestion in the text.
    host.gameOptionCurrent = 1;
    host.gameDoubtSuggest = "Pokémon Emerald";
    ui.overlay = PD_OVERLAY_WRONG_GAME;
    pd_ui_draw(&ui, &canvas, &unknown, &snap, &host);
    if (getenv("PD_SHOT_DIR")) shot(&canvas, "game-wrong.ppm");
    assert(has(&ui, HIT_GAME_KEEP) && has(&ui, HIT_GAME_AGAIN));
    assert(pd_ui_back(&ui) && pd_ui_take_action(&ui) == PD_ACTION_GAME_KEEP && ui.overlay == PD_OVERLAY_NONE);
    ui.overlay = PD_OVERLAY_WRONG_GAME;
    host.gameDoubtSuggest = NULL;
    pd_ui_draw(&ui, &canvas, &unknown, &snap, &host);
    tap(&ui, HIT_GAME_AGAIN);
    assert(ui.overlay == PD_OVERLAY_PICK_GAME && pd_ui_take_action(&ui) == PD_ACTION_NONE);
    pd_ui_draw(&ui, &canvas, &unknown, &snap, &host);
    assert(has(&ui, HIT_GAME_OPTION + 2));
    ui.overlay = PD_OVERLAY_WRONG_GAME;
    pd_ui_draw(&ui, &canvas, &unknown, &snap, &host);
    tap(&ui, HIT_GAME_KEEP);
    assert(pd_ui_take_action(&ui) == PD_ACTION_GAME_KEEP && ui.overlay == PD_OVERLAY_NONE);
    puts("PASS WHICH GAME IS THIS?: options by header code, a pick, the page, PLAYS AS, NONE OF THESE, WRONG GAME?");
}

int main(void) {
    test_battle_numbers();
    test_hunt();
    test_handheld_navigation();
    test_crystal_guide();
    test_dex_evolutions();
    test_dex_machine_tables();
    test_battle_foe_details();
    test_shiny_odds_pick();
    test_catch_fishing_rows();
    test_game_picker();
    struct pd_settings settings={.ffSpeed=2};struct pd_ui ui;
    pd_ui_init(&ui,&settings);ui.tab=PD_TAB_SETTINGS;
    struct pd_snapshot snap={0};struct pd_game game={0};
    struct pd_host_info host={.hasState=true};struct pd_canvas c;
    for(int size=0;size<2;size++) {
        pd_canvas_init(&c,size?512:320,size?384:240,pixels);
        pd_ui_draw(&ui,&c,&game,&snap,NULL);assert(has(&ui,HIT_SETTING+SETTING_SCREEN));
        pd_ui_draw(&ui,&c,&game,&snap,&host);assert(has(&ui,HIT_SETTING+SETTING_SCREEN));
        host.hideScreenMode=true;pd_ui_draw(&ui,&c,&game,&snap,&host);
        assert(!has(&ui,HIT_SETTING+SETTING_SCREEN));
        // FAST-FORWARD heads the list (FF / SPEED, the app's first group); SAVE / LOAD / LEAVE end it, under a line (as
        // the app's CLOSE GAME / RESTART GAME), shown once it's scrolled down.
        assert(has(&ui,HIT_SETTING+SETTING_FF));
        ui.settingsScroll=10000;pd_ui_draw(&ui,&c,&game,&snap,&host);
        for(int row=SETTING_SAVE_STATE;row<=SETTING_LEAVE;row++)assert(has(&ui,HIT_SETTING+row));
        ui.settingsScroll=0;pd_ui_draw(&ui,&c,&game,&snap,&host);
        for(int i=0;i<ui.hitCount;i++)if(ui.hits[i].id==HIT_SETTING+SETTING_FF) {
            struct pd_hit h=ui.hits[i];pd_ui_touch(&ui,h.x+1,h.y+1,true);pd_ui_touch(&ui,h.x+1,h.y+1,false);break;
        }
        assert(ui.overlay==PD_OVERLAY_PICK_FF);assert(pd_ui_back(&ui));host.hideScreenMode=false;
    }
    // EXPAND hosts: ASPECT opens a pick-list; AUTO ZOOM IN shows once it isn't
    // ORIGINAL and flips in place; a game EXPAND can't do shows ASPECT untappable.
    pd_canvas_init(&c,512,384,pixels);
    struct pd_host_info wide={.hideScreenMode=true,.hasExpand=true,.expandGame=true};
    pd_settings_defaults(&settings);ui.overlay=PD_OVERLAY_NONE;
    pd_ui_draw(&ui,&c,&game,&snap,NULL);assert(!has(&ui,HIT_SETTING+SETTING_ASPECT));
    pd_ui_draw(&ui,&c,&game,&snap,&wide);
    assert(has(&ui,HIT_SETTING+SETTING_ASPECT) && !has(&ui,HIT_SETTING+SETTING_AUTO_ZOOM));
    tap(&ui,HIT_SETTING+SETTING_ASPECT);assert(ui.overlay==PD_OVERLAY_PICK_ASPECT);
    pd_ui_draw(&ui,&c,&game,&snap,&wide);tap(&ui,HIT_OPTION+PD_ASPECT_ZOOM_OUT);
    assert(ui.overlay==PD_OVERLAY_NONE && settings.aspect==PD_ASPECT_ZOOM_OUT);
    assert(pd_ui_take_action(&ui)==PD_ACTION_SETTINGS_CHANGED);
    pd_ui_draw(&ui,&c,&game,&snap,&wide);assert(has(&ui,HIT_SETTING+SETTING_AUTO_ZOOM) && settings.autoZoom);
    tap(&ui,HIT_SETTING+SETTING_AUTO_ZOOM);assert(!settings.autoZoom);
    assert(pd_ui_take_action(&ui)==PD_ACTION_SETTINGS_CHANGED);
    wide.expandGame=false;pd_ui_draw(&ui,&c,&game,&snap,&wide);
    assert(!has(&ui,HIT_SETTING+SETTING_ASPECT) && !has(&ui,HIT_SETTING+SETTING_AUTO_ZOOM));
    // Saved and read back; a file from before (no aspect / autozoom keys) keeps the defaults.
    // The test's own file beside the binary: CTest can run with a POSIX TEMP the native process cannot open.
    const char* path="pd-host-display-settings.ini";
    assert(pd_settings_save(&settings,path));
    struct pd_settings back;assert(pd_settings_load(&back,path));
    assert(back.aspect==PD_ASPECT_ZOOM_OUT && !back.autoZoom && back.ffSpeed==settings.ffSpeed);
    // The app's BATTLE VIEW and FOE IVS: saved and read back, and a file from before reads infofirst as INFO.
    settings.battleView=2;settings.showFoeIvs=true;assert(pd_settings_save(&settings,path));
    assert(pd_settings_load(&back,path) && back.battleView==2 && back.showFoeIvs);
    FILE* legacy=fopen(path,"w");fputs("infofirst=1\n",legacy);fclose(legacy);
    assert(pd_settings_load(&back,path) && back.battleView==1 && !back.showFoeIvs);
    settings.battleView=0;settings.showFoeIvs=false;
    FILE* old=fopen(path,"w");fputs("screen=1\nff=3\nguide=0\n",old);fclose(old);
    assert(pd_settings_load(&back,path) && back.aspect==PD_ASPECT_ORIGINAL && back.autoZoom && back.ffSpeed==3);
    // A second save over the first is read back (1.6.0's 3DS kept the first file forever), and the Old 3DS's switch too.
    settings.darkMode=true;settings.theme=3;settings.expandOff=true;assert(pd_settings_save(&settings,path));
    settings.theme=5;assert(pd_settings_save(&settings,path));
    assert(pd_settings_load(&back,path) && back.darkMode && back.theme==5 && back.expandOff);
    // Cut off between the 3DS's remove and rename: the .tmp is read.
    char tmpPath[512];snprintf(tmpPath,sizeof tmpPath,"%s.tmp",path);
    remove(tmpPath);assert(rename(path,tmpPath)==0);
    assert(pd_settings_load(&back,path) && back.theme==5);
    remove(tmpPath);settings.darkMode=false;settings.theme=0;settings.expandOff=false;
    remove(path);
    // PARTY at a Linux canvas size: Android's slot, edge to edge, three columns past 2:1 (426x240's tab).
    // The selected look (orange outline) follows the host's D-pad focus, else slot 0; empty slots are
    // faint and take no taps.
    static uint32_t partyPx[426*240];
    pd_canvas_init(&c,426,240,partyPx);
    struct pd_snapshot party={.valid=true,.partyCount=3};
    for(int i=0;i<3;i++){party.party[i].species=1+i;party.party[i].level=5;party.party[i].hp=10;party.party[i].maxHp=20;}
    // A FireRed rev 1 header: a supported game (no ROM bytes, so no icons).
    uint8_t header[0xC0]={0};memcpy(header+0xAC,"BPRE",4);header[0xBC]=1;
    struct pd_game fr;pd_game_detect(&fr,header,0x1000000);assert(fr.cfg);
    ui.tab=PD_TAB_PARTY;ui.summarySlot=-1;ui.focusId=-1;
    pd_ui_draw(&ui,&c,&fr,&party,&noHost);
    struct pd_hit cell[3];int slots=0;
    for(int i=0;i<ui.hitCount;i++)if(ui.hits[i].id>=HIT_SLOT&&ui.hits[i].id<HIT_SLOT+3)cell[ui.hits[i].id-HIT_SLOT]=ui.hits[i],slots++;
    assert(slots==3 && cell[1].y==cell[0].y && cell[2].y==cell[0].y && cell[1].x>cell[0].x && cell[2].x>cell[1].x);
    assert(cell[2].x+cell[2].w-cell[0].x>426*9/10); // edge to edge (less the Poke Ball overhang)
    // Slot i's frame top edge (a slot's hit is its frame).
    #define FRAME_TOP(i) partyPx[cell[i].y*426+cell[i].x+20]
    assert(FRAME_TOP(0)==0xFF7331 && FRAME_TOP(2)==0x4A4A63);
    ui.focusId=HIT_SLOT+2;pd_ui_draw(&ui,&c,&fr,&party,&noHost);
    assert(FRAME_TOP(0)==0x4A4A63 && FRAME_TOP(2)==0xFF7331);
    // The empty row's outlines are blended into the backdrop, never drawn solid.
    int solid=0;
    for(int y=cell[0].y+cell[0].h;y<240;y++)for(int x=0;x<426;x++)solid+=partyPx[y*426+x]==0x4A4A63;
    assert(solid==0);
    // QUICK HATCH: an Egg's summary gets HATCH where the host hatches and the setting is on; it asks the host.
    {
        struct pd_host_info hatchHost={.batteryPct=-1,.quickHatchSupported=true};
        party.party[1].egg=true;
        ui.summarySlot=1;ui.focusId=-1;
        pd_ui_draw(&ui,&c,&fr,&party,&hatchHost);
        assert(!has(&ui,HIT_SUMMARY_HATCH)); // QUICK HATCH off
        settings.quickHatch=true;
        pd_ui_draw(&ui,&c,&fr,&party,&hatchHost);
        assert(has(&ui,HIT_SUMMARY_HATCH));
        if (getenv("PD_SHOT_DIR")) shot(&c, "quick-hatch-summary.ppm");
        tap(&ui,HIT_SUMMARY_HATCH);
        assert(pd_ui_take_action(&ui)==PD_ACTION_QUICK_HATCH);
        ui.summarySlot=0;
        pd_ui_draw(&ui,&c,&fr,&party,&hatchHost);
        assert(!has(&ui,HIT_SUMMARY_HATCH)); // not an Egg
        party.party[1].egg=false;settings.quickHatch=false;ui.summarySlot=-1;
    }
    // The handheld shoulders include More, with disabled cards off the bar.
    pd_ui_init(&ui,&settings);
    ui.shoulderTabs = ui.handheldParty = true;
    settings.tabBar = (1 << PD_TAB_PARTY) | (1 << PD_TAB_BAG);
    pd_ui_draw(&ui,&c,&fr,&party,&noHost);
    assert(!has(&ui,HIT_TAB + PD_TAB_MAP) && has(&ui,HIT_MORE));
    pd_ui_next_tab(&ui,1);
    assert(ui.tab == PD_TAB_BAG && ui.overlay == PD_OVERLAY_NONE);
    pd_ui_next_tab(&ui,1);
    assert(ui.overlay == PD_OVERLAY_MORE && pd_ui_tab_menu_count(&ui) >= 1);
    pd_ui_next_tab(&ui,1);
    assert(ui.tab == PD_TAB_SETTINGS && ui.overlay == PD_OVERLAY_NONE);
    pd_ui_next_tab(&ui,-1);
    assert(ui.overlay == PD_OVERLAY_MORE);
    pd_ui_tab_menu_choose(&ui,0);
    assert(ui.moreOpened && ui.overlay == PD_OVERLAY_NONE);
    pd_ui_next_tab(&ui,-1);
    assert(ui.tab == PD_TAB_BAG && !ui.moreOpened);

    // A and Select act on the open Pokémon regardless of the last cursor hit.
    ui.tab = PD_TAB_PARTY;
    ui.summarySlot = 0;
    ui.focusId = HIT_TAB + PD_TAB_MAP;
    party.party[0].stats.valid = party.party[1].stats.valid = true;
    pd_ui_party_summary_control(&ui,&party,0,0,true,false);
    assert(ui.tab == PD_TAB_PARTY && ui.summaryStats);
    ui.summaryCanLearn = true;
    ui.summaryLearnLast = 5;
    pd_ui_party_summary_control(&ui,&party,0,0,false,true);
    assert(ui.summaryLearn && !ui.summaryStats);
    pd_ui_party_summary_control(&ui,&party,1,0,false,false);
    assert(ui.summaryLearnRow == 1);
    pd_ui_party_summary_control(&ui,&party,0,1,false,false);
    assert(ui.summarySlot == 1 && ui.summaryLearnRow == 0);
    pd_ui_party_summary_control(&ui,&party,0,0,true,false);
    assert(!ui.summaryLearn && !ui.summaryStats);
    settings.tabBar = PD_TAB_BAR_DEFAULT;
    // In handheld battles, only the Party chip changes, even with focus enabled.
    pd_ui_init(&ui,&settings);
    ui.shoulderTabs = true;
    pd_ui_draw(&ui,&c,&fr,&party,&noHost);
    bool chipsBefore[PD_TAB_COUNT];
    for (int i=0;i<PD_TAB_COUNT;i++) chipsBefore[i]=has(&ui,HIT_TAB+i);
    const bool moreBefore=has(&ui,HIT_MORE);
    ui.keyFocus = ui.battleOnBar = true;
    ui.tab = PD_TAB_BATTLE;
    pd_ui_draw(&ui,&c,&fr,&party,&noHost);
    assert(!has(&ui,HIT_SHOULDER_L) && !has(&ui,HIT_SHOULDER_R));
    assert(has(&ui,HIT_TAB+PD_TAB_BATTLE) && !has(&ui,HIT_TAB+PD_TAB_PARTY));
    for (int i=0;i<PD_TAB_COUNT;i++)
        if (i!=PD_TAB_BATTLE && i!=PD_TAB_PARTY) assert(chipsBefore[i]==has(&ui,HIT_TAB+i));
    assert(moreBefore==has(&ui,HIT_MORE));

    // The open Bag tab runs on into the list (one shape, like the app's bag): no backdrop left between the two frames.
    struct pd_game bagGame=fr;
    party.bagOk=true;
    for(int gb=0;gb<2;gb++){
        if(gb)bagGame.kind=PD_GAME_GB;
        pd_ui_init(&ui,&settings);
        ui.tab=PD_TAB_BAG;
        pd_backdrop(&c);
        const int panelX=MARGIN+c.w*27/100-3;
        const int y=CONTENT_Y+11;
        uint32_t gap[4];
        memcpy(gap,partyPx+y*c.w+panelX-4,sizeof gap);
        pd_ui_bag_view(&ui,&c,&bagGame,&party);
        assert(memcmp(gap,partyPx+y*c.w+panelX-4,sizeof gap));
        assert(has(&ui,HIT_BAG_TAB) && has(&ui,HIT_BAG_LIST));
    }
    // The DS inventory uses the shared Bag sort and hides empty pockets.
    struct pd_item bagItems[] = {{2, 8}, {1, 1}, {3, 12}};
    const struct pd_bag_source bagSource = {
        .ctx=bagItems, .tabs=4, .count=3, .pocketName=test_pocket_name,
        .item=test_bag_item, .name=test_bag_name,
    };
    pd_ui_init(&ui,&settings);
    ui.shoulderTabs = true;
    ui.bagSource = &bagSource;
    ui.bagDetails = true;
    ui.bagPocket = 1; // empty, with occupied pockets 2 and 3
    pd_ui_bag_view(&ui,&c,&fr,&party);
    assert(ui.bagPocket == 0 && ui.bagTabCount == 3 && ui.bagPocketMask == 13);
    // Its tabs are keyed by its own pocket ids, so a tap opens that pocket.
    assert(has(&ui,HIT_BAG_TAB) && has(&ui,HIT_BAG_TAB+2) && has(&ui,HIT_BAG_TAB+3) && !has(&ui,HIT_BAG_TAB+1));
    assert(has(&ui,HIT_BAG_SORT));
    {
        // The D-pad's walk down the pocket tab bar stops at its ends, and its cursor is drawn on the tab it is on.
        const int keys[] = {0, 2, 3};
        assert(pd_ui_bag_tab_step(keys, 3, 0, 1) == 2 && pd_ui_bag_tab_step(keys, 3, 2, 1) == 3);
        assert(pd_ui_bag_tab_step(keys, 3, 3, 1) == 3 && pd_ui_bag_tab_step(keys, 3, 0, -1) == 0);
        assert(pd_ui_bag_tab_step(keys, 3, 3, -1) == 2 && pd_ui_bag_tab_step(keys, 3, 2, 0) == 2);
        static uint32_t plain[426 * 240];
        const size_t bytes = sizeof plain;
        assert((size_t) c.w * c.h * sizeof(uint32_t) == bytes);
        ui.bagTabs = false;
        pd_ui_bag_view(&ui,&c,&fr,&party);
        memcpy(plain, partyPx, bytes);
        ui.bagTabs = true;
        ui.bagTabKey = 2;
        pd_ui_bag_view(&ui,&c,&fr,&party);
        assert(memcmp(plain, partyPx, bytes) != 0);
        ui.bagTabs = false;
        pd_ui_bag_view(&ui,&c,&fr,&party);
        assert(!memcmp(plain, partyPx, bytes));
    }
    const int first[] = {2, 1, 3, 2};
    for (int i=0;i<4;i++) {
        ui.bagDetails = true;
        ui.bagSelected = 0;
        pd_ui_bag_view(&ui,&c,&fr,&party);
        assert(ui.bagItemShown == first[i]);
        pd_ui_bag_cycle_sort(&ui);
    }
    struct pd_bag_source empty = bagSource;
    empty.count = 0;
    ui.bagSource = &empty;
    const int seam = MARGIN + c.w * 27 / 100 - 4, seamY = CONTENT_Y + 11;
    pd_backdrop(&c);
    uint32_t handheldGap[4];
    memcpy(handheldGap, partyPx + seamY * c.w + seam, sizeof handheldGap);
    pd_ui_bag_view(&ui,&c,&fr,&party);
    assert(!memcmp(handheldGap, partyPx + seamY * c.w + seam, sizeof handheldGap));
    assert(ui.bagTabCount == 1 && ui.bagPocketMask == 1 && !has(&ui,HIT_BAG_TAB+1));
    // Native GBA pockets also use the common sorting and keep cartridge order in Default.
    ui.bagSource = NULL;
    party.bag[PD_POCKET_BALLS].count = 3;
    memcpy(party.bag[PD_POCKET_BALLS].items,bagItems,sizeof bagItems);
    ui.bagSort = 0;
    const int gbaFirst[] = {2, 3, 3, 2}; // Ultra Ball, Great Ball, Great Ball, Ultra Ball
    for (int i=0;i<4;i++) {
        ui.bagSelected = 0;
        pd_ui_bag_view(&ui,&c,&fr,&party);
        assert(ui.bagTabCount == 2 && ui.bagItemShown == gbaFirst[i]);
        pd_ui_bag_cycle_sort(&ui);
    }
    puts("PASS default/null host, optional scaling row, remaining settings and FF interaction, EXPAND rows, party grid");
}
