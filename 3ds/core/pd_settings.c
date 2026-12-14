#include "pd_settings.h"
#include "pd_style.h"
#include "pd_tr.h"

#include <stdio.h>
#include <time.h>
#include <stdlib.h>
#include <string.h>

void pd_settings_defaults(struct pd_settings* s) {
    s->screenMode = PD_SCREEN_SHARP;
    s->ffSpeed = PD_FF_MIN;
    s->guideNotice = 0;
    // SHARP 1.5x everywhere: the Linux / libretro cores and the host tests (the user's call, 2026-11-16) and the 3DS (2026-11-17:
    // EXPAND, its default for 1.6.0, took frames and memory a 3DS in the 80 MB mode doesn't have to spare); EXPAND is in VIEW.
    s->aspect = PD_ASPECT_ORIGINAL;
    s->zoom = 0;
    s->autoZoom = true;
    s->autoZoomText = PD_AUTO_ZOOM_1X;
    s->autoZoomMenu = PD_AUTO_ZOOM_1X;
    s->autoZoomBattle = PD_AUTO_ZOOM_1X;
    s->autoZoomOther = PD_AUTO_ZOOM_1X;
    s->wildOff = false;
    s->tabBar = PD_TAB_BAR_DEFAULT;
    s->hud = true;
    s->statusBar = true;
    s->hudHidden = 0;
    s->hudLayout = PD_HUD_CORNERS;
    s->hudLook = PD_HUD_GLASS;
    s->hudSize = PD_HUD_NORMAL;
    s->scaling = PD_SCALE_INTEGER;
    s->ffAudio = false;
    s->ffMusicOff = false;
    s->rewind = false;
    s->runIndoors = false;
    s->quickGrid = false;
    s->lcdFilter = false;
    s->quickBtn = PD_BTN_L3; // L3, as the app's QUICK MENU hotkey
    s->companionBtn = PD_BTN_X;
    s->hudBtn = PD_BTN_NONE;
    s->hideHints = false;
    s->oneTapMoves = false;
    s->battleGen5 = false;
    s->noBattleInfo = false;
    s->battleView = 0;
    s->showFoeIvs = false; // the app's default: the foe's hidden stats stay off until asked for
    s->flyClassic = false;
    s->expandOff = false;
    s->flightAnywhere = false;
    s->flightVehicle = 0;
    s->gameSpeed = 0;
    s->reusableTms = s->instantText = s->tradeEvos = false;
    s->autoRefill = s->shinyAlert = false;
    s->lowHpBeep = s->fieldPoison = true;
    s->noHms = s->expShare = s->levelCap = s->shinyOdds = s->bossRetry = s->healParty = false;
    s->runningShoes = s->hideBattleMenu = s->turboA = s->turboB = false;
    s->lastBall = true; // LAST BALL on, as the app's default
    for (int i = 0; i < PD_SCENES; i++) s->sceneSpeed[i] = 0;
    s->gameVolume = 100;
    s->gameMuted = false;
    s->autoRun = false;
    s->darkMode = false;
    s->ffNormal = false;
    s->cheats = false;
    s->theme = 8; // POKéDAISY
    s->themeBefore = 8;
    s->libraryGrid = false;
    s->libraryRecent = false;
    s->language = PD_LANG_AUTO;
    s->autoResume = true; // RESUME GAMES on, as the app's default
    s->tips = true;       // TIPS on, as the app's default
    // The desktop companion's own switches: pictures and popups on, the click and its effects on, no overlay and the
    // normal font, so a fresh settings file draws exactly what the desktop builds always drew.
    s->pokemonPictures = s->itemPopups = s->clickSound = s->audioEffects = true;
    s->battleFocus = s->lightCompanion = s->swapScreens = s->singleScreen = s->touchStretch = false;
    s->tabAnimations = s->jumpBattle = true;
    s->overlay = 0;
}

const int PD_FF_SPEEDS[PD_FF_CHOICES] = {2, 3, 4, 5, 6, 8, 10, 0};

int pd_ff_index(int speed) {
    for (int i = 0; i < PD_FF_CHOICES; i++)
        if (PD_FF_SPEEDS[i] == speed) return i;
    return 0;
}

static bool int_in(const char* v, int lo, int hi, int* out) {
    char* end;
    long n = strtol(v, &end, 10);
    if (end == v || n < lo || n > hi) return false;
    *out = (int) n;
    return true;
}

bool pd_settings_load(struct pd_settings* s, const char* path) {
    pd_settings_defaults(s);
    bool quickBtnCurrent = false, haveBattleView = false, legacyInfoFirst = false;
    bool hasAzText = false;
    FILE* f = fopen(path, "r");
    if (!f) {
        // A save cut off between its remove and its rename (the 3DS's, pd_settings_save) left the new file as .tmp.
        char tmp[1100];
        snprintf(tmp, sizeof(tmp), "%s.tmp", path);
        f = fopen(tmp, "r");
    }
    if (!f) return false;
    char line[128];
    while (fgets(line, sizeof(line), f)) {
        char* eq = strchr(line, '=');
        if (!eq) continue;
        *eq = 0;
        const char* key = line;
        const char* value = eq + 1;
        if (!strcmp(key, "screen")) int_in(value, 0, PD_SCREEN_MODES - 1, &s->screenMode);
        else if (!strcmp(key, "ff")) {
            int n;
            if (int_in(value, 0, 10, &n) && PD_FF_SPEEDS[pd_ff_index(n)] == n) s->ffSpeed = n;
        }
        else if (!strcmp(key, "guide")) int_in(value, 0, 0x7FFFFFFF, &s->guideNotice);
        else if (!strcmp(key, "dark")) s->darkMode = atoi(value) != 0;
        else if (!strcmp(key, "fontpixel")) s->fontPixel = atoi(value) != 0;
        else if (!strcmp(key, "ffmusic")) s->ffMusicOff = atoi(value) == 0;
        else if (!strcmp(key, "ffnormal")) s->ffNormal = atoi(value) != 0;
        else if (!strcmp(key, "cheats")) s->cheats = atoi(value) != 0;
        else if (!strcmp(key, "theme")) int_in(value, 0, 99, &s->theme);
        else if (!strcmp(key, "themebefore")) int_in(value, 0, 99, &s->themeBefore);
        else if (!strcmp(key, "lang")) {
            char code[8];
            snprintf(code, sizeof code, "%s", value);
            code[strcspn(code, "\r\n")] = 0;
            s->language = pd_lang_of_code(code);
        }
        else if (!strcmp(key, "librarygrid")) s->libraryGrid = atoi(value) != 0;
        else if (!strcmp(key, "libraryrecent")) s->libraryRecent = atoi(value) != 0;
        else if (!strcmp(key, "aspect")) int_in(value, 0, PD_ASPECTS - 1, &s->aspect);
        else if (!strcmp(key, "zoom")) int_in(value, 0, 7, &s->zoom);
        else if (!strcmp(key, "autozoom")) {
            int on;
            if (int_in(value, 0, 1, &on)) s->autoZoom = on;
        } else if (!strcmp(key, "aztext")) {
            if (int_in(value, 0, PD_AUTO_ZOOM_SCENES - 1, &s->autoZoomText)) hasAzText = true;
        } else if (!strcmp(key, "azmenu")) int_in(value, 0, PD_AUTO_ZOOM_SCENES - 1, &s->autoZoomMenu);
        else if (!strcmp(key, "azbattle")) int_in(value, 0, PD_AUTO_ZOOM_SCENES - 1, &s->autoZoomBattle);
        else if (!strcmp(key, "azother")) int_in(value, 0, PD_AUTO_ZOOM_SCENES - 1, &s->autoZoomOther);
        else if (!strcmp(key, "perf")) {
            int on;
            if (int_in(value, 0, 1, &on)) s->showPerf = on;
        } else if (!strcmp(key, "wildoff")) {
            int on;
            if (int_in(value, 0, 1, &on)) s->wildOff = on;
        } else if (!strcmp(key, "tabs")) {
            int bits;
            if (int_in(value, 1, (1 << PD_TAB_COUNT) - 1, &bits)) s->tabBar = bits;
        } else if (!strcmp(key, "hud")) {
            int on;
            if (int_in(value, 0, 1, &on)) s->hud = on;
        } else if (!strcmp(key, "statusbar")) {
            int on;
            if (int_in(value, 0, 1, &on)) s->statusBar = on;
        } else if (!strcmp(key, "lcd")) {
            int on;
            if (int_in(value, 0, 1, &on)) s->lcdFilter = on;
        } else if (!strcmp(key, "quickgrid")) {
            int on;
            if (int_in(value, 0, 1, &on)) s->quickGrid = on;
        } else if (!strcmp(key, "hudhide")) {
            int bits;
            if (int_in(value, 0, (1 << PD_HUD_PARTS) - 1, &bits)) s->hudHidden = bits;
        } else if (!strcmp(key, "hudlayout")) int_in(value, 0, PD_HUD_LAYOUTS - 1, &s->hudLayout);
        else if (!strcmp(key, "hudlook")) int_in(value, 0, PD_HUD_LOOKS - 1, &s->hudLook);
        else if (!strcmp(key, "hudsize")) int_in(value, 0, PD_HUD_SIZES - 1, &s->hudSize);
        else if (!strcmp(key, "scaling")) int_in(value, 0, PD_SCALINGS - 1, &s->scaling);
        else if (!strcmp(key, "quickbtn")) int_in(value, 0, PD_BTN_L3, &s->quickBtn);
        else if (!strcmp(key, "companionbtn")) int_in(value, 0, PD_BTN_L3, &s->companionBtn);
        else if (!strcmp(key, "quickbtnrev")) quickBtnCurrent = atoi(value) != 0;
        else if (!strcmp(key, "hudbtn")) int_in(value, 0, PD_BUTTONS - 1, &s->hudBtn);
        else if (!strcmp(key, "speed")) int_in(value, 0, PD_GAME_SPEED_COUNT - 1, &s->gameSpeed);
        else if (!strcmp(key, "volume")) int_in(value, 20, 100, &s->gameVolume);
        else if (!strcmp(key, "flyon")) int_in(value, 0, 3, &s->flightVehicle);
        else if (!strncmp(key, "scene", 5) && key[5] >= '0' && key[5] < '0' + PD_SCENES && !key[6])
            int_in(value, 0, PD_SCENE_SPEED_COUNT - 1, &s->sceneSpeed[key[5] - '0']);
        else if (!strcmp(key, "battleview")) {
            int n;
            if (int_in(value, 0, 2, &n)) {
                s->battleView = n;
                haveBattleView = true;
            }
        }
        else if (!strcmp(key, "infofirst")) {
            int n;
            if (int_in(value, 0, 1, &n)) legacyInfoFirst = n != 0;
        }
        else if (!strcmp(key, "foeivs")) s->showFoeIvs = atoi(value) != 0;
        else if (!strcmp(key, "pokemonpictures")) s->pokemonPictures = atoi(value) != 0;
        else if (!strcmp(key, "battlefocus")) s->battleFocus = atoi(value) != 0;
        else if (!strcmp(key, "itempopups")) s->itemPopups = atoi(value) != 0;
        else if (!strcmp(key, "clicksound")) s->clickSound = atoi(value) != 0;
        else if (!strcmp(key, "audioeffects")) s->audioEffects = atoi(value) != 0;
        else if (!strcmp(key, "lightcompanion")) s->lightCompanion = atoi(value) != 0;
        else if (!strcmp(key, "swapscreens")) s->swapScreens = atoi(value) != 0;
        else if (!strcmp(key, "singlescreen")) s->singleScreen = atoi(value) != 0;
        else if (!strcmp(key, "touchstretch")) s->touchStretch = atoi(value) != 0;
        else if (!strcmp(key, "tabanimations")) s->tabAnimations = atoi(value) != 0;
        else if (!strcmp(key, "jumpbattle")) s->jumpBattle = atoi(value) != 0;
        else if (!strcmp(key, "overlay")) int_in(value, 0, 2, &s->overlay);
        else {
            int on;
            bool* b = !strcmp(key, "ffaudio") ? &s->ffAudio : !strcmp(key, "rewind") ? &s->rewind
                    : !strcmp(key, "runindoors") ? &s->runIndoors : !strcmp(key, "nohints") ? &s->hideHints
                    : !strcmp(key, "onetap") ? &s->oneTapMoves : !strcmp(key, "mute") ? &s->gameMuted
                    : !strcmp(key, "autorun") ? &s->autoRun : !strcmp(key, "gen5") ? &s->battleGen5
                    : !strcmp(key, "noinfo") ? &s->noBattleInfo
                    : !strcmp(key, "flyclassic") ? &s->flyClassic : !strcmp(key, "reusabletms") ? &s->reusableTms
                    : !strcmp(key, "instanttext") ? &s->instantText : !strcmp(key, "autorefill") ? &s->autoRefill
                    : !strcmp(key, "lowhpbeep") ? &s->lowHpBeep : !strcmp(key, "fieldpoison") ? &s->fieldPoison
                    : !strcmp(key, "shinyalert") ? &s->shinyAlert : !strcmp(key, "tradeevos") ? &s->tradeEvos
                    : !strcmp(key, "nohms") ? &s->noHms : !strcmp(key, "expshare") ? &s->expShare
                    : !strcmp(key, "levelcap") ? &s->levelCap : !strcmp(key, "shinyodds") ? &s->shinyOdds
                    : !strcmp(key, "bossretry") ? &s->bossRetry : !strcmp(key, "healparty") ? &s->healParty
                    : !strcmp(key, "runningshoes") ? &s->runningShoes : !strcmp(key, "hidebattlemenu") ? &s->hideBattleMenu
                    : !strcmp(key, "lastball") ? &s->lastBall : !strcmp(key, "turboa") ? &s->turboA
                    : !strcmp(key, "turbob") ? &s->turboB
                    // FLIGHT AREA: "flightanywhere" as the Linux / libretro hosts write it, "flyanywhere" as 3DS builds did
                    : !strcmp(key, "flightanywhere") || !strcmp(key, "flyanywhere") ? &s->flightAnywhere
                    : !strcmp(key, "resume") ? &s->autoResume : !strcmp(key, "tips") ? &s->tips
                    : !strcmp(key, "expandoff") ? &s->expandOff : NULL;
            if (b && int_in(value, 0, 1, &on)) *b = on;
        }
    }
    if (!haveBattleView && legacyInfoFirst) s->battleView = 1;
    // The quick menu moved from Y to L3 with the app. A settings file written before the move has no
    // quickbtnrev: its Y is the old default, so move it. A later Y choice is kept by the marker.
    if (!quickBtnCurrent && s->quickBtn == PD_BTN_Y) s->quickBtn = PD_BTN_L3;
    if (s->quickBtn == PD_BTN_NONE) s->quickBtn = PD_BTN_L3; // old files could store the cursor's NONE
    if (s->companionBtn == PD_BTN_NONE) s->companionBtn = PD_BTN_X;
    // VIEW has no PIXEL 1x or SHARP 1.25x of the game's own picture any more: SHARP 1.5x; EXPAND's PIXEL read as 1.25x.
    if (s->aspect == PD_ASPECT_ORIGINAL && (s->screenMode == PD_SCREEN_PIXEL || s->screenMode == PD_SCREEN_SHARP_125))
        s->screenMode = PD_SCREEN_SHARP;
    else if (s->aspect != PD_ASPECT_ORIGINAL && s->screenMode == PD_SCREEN_PIXEL)
        s->screenMode = PD_SCREEN_SHARP_125;
    // A seasonal theme goes back to the one it was put on over once its window closes (Android restores it the same way).
    const struct pd_theme* worn = pd_theme_current(s);
    if (worn && worn->seasonal && !pd_theme_available(worn, time(NULL))) {
        int before = s->themeBefore;
        const struct pd_theme* back = NULL;
        for (int i = 0; i < pd_theme_count; i++)
            if (pd_themes[i].id == before) back = &pd_themes[i];
        s->theme = back && !back->seasonal ? before : 8;
    }
    // A file from before the per-screen rows: TEXT BOXES keeps what AUTO ZOOM IN said (ON = 1x, OFF = KEEP).
    if (!hasAzText) s->autoZoomText = s->autoZoom ? PD_AUTO_ZOOM_1X : PD_AUTO_ZOOM_KEEP;
    fclose(f);
    return true;
}

// plorpOS: through a temporary file and a rename, as plorpOS writes it, so neither reads half a file.
bool pd_settings_save(const struct pd_settings* s, const char* path) {
    char tmp[1100];
    snprintf(tmp, sizeof(tmp), "%s.tmp", path);
    FILE* f = fopen(tmp, "w");
    if (!f) return false;
    fprintf(f, "screen=%d\nff=%d\nguide=%d\naspect=%d\nzoom=%d\nautozoom=%d\naztext=%d\nazmenu=%d\nazbattle=%d\nazother=%d\nwildoff=%d\ntabs=%d\nhud=%d\nstatusbar=%d\nhudhide=%d\nquickgrid=%d\nlcd=%d\n",
            s->screenMode, s->ffSpeed, s->guideNotice, s->aspect, s->zoom, s->autoZoom ? 1 : 0,
            s->autoZoomText, s->autoZoomMenu, s->autoZoomBattle, s->autoZoomOther, s->wildOff ? 1 : 0, s->tabBar,
            s->hud ? 1 : 0, s->statusBar ? 1 : 0, s->hudHidden, s->quickGrid ? 1 : 0, s->lcdFilter ? 1 : 0);
    fprintf(f, "hudlayout=%d\nhudlook=%d\nhudsize=%d\n", s->hudLayout, s->hudLook, s->hudSize);
    fprintf(f, "scaling=%d\nffaudio=%d\nrewind=%d\nrunindoors=%d\n", s->scaling, s->ffAudio ? 1 : 0,
            s->rewind ? 1 : 0, s->runIndoors ? 1 : 0);
    fprintf(f, "quickbtn=%d\ncompanionbtn=%d\nhudbtn=%d\nquickbtnrev=1\n", s->quickBtn, s->companionBtn, s->hudBtn);
    fprintf(f, "dark=%d\ntheme=%d\nthemebefore=%d\nffnormal=%d\ncheats=%d\n", s->darkMode, s->theme, s->themeBefore,
            s->ffNormal, s->cheats);
    fprintf(f, "fontpixel=%d\nffmusic=%d\n", s->fontPixel ? 1 : 0, s->ffMusicOff ? 0 : 1);
    fprintf(f, "librarygrid=%d\nlibraryrecent=%d\n", s->libraryGrid, s->libraryRecent);
    fprintf(f, "speed=%d\nvolume=%d\nnohints=%d\nonetap=%d\nmute=%d\nautorun=%d\nperf=%d\n", s->gameSpeed,
            s->gameVolume, s->hideHints, s->oneTapMoves, s->gameMuted, s->autoRun, s->showPerf ? 1 : 0);
    fprintf(f, "gen5=%d\nnoinfo=%d\nbattleview=%d\ninfofirst=%d\nfoeivs=%d\n", s->battleGen5 ? 1 : 0, s->noBattleInfo ? 1 : 0,
            s->battleView, s->battleView == 1 ? 1 : 0, s->showFoeIvs ? 1 : 0);
    fprintf(f, "flyclassic=%d\nflightanywhere=%d\nflyon=%d\n", s->flyClassic ? 1 : 0, s->flightAnywhere ? 1 : 0, s->flightVehicle);
    fprintf(f, "reusabletms=%d\ninstanttext=%d\ntradeevos=%d\n", s->reusableTms ? 1 : 0, s->instantText ? 1 : 0, s->tradeEvos ? 1 : 0);
    fprintf(f, "autorefill=%d\nlowhpbeep=%d\nfieldpoison=%d\nshinyalert=%d\n", s->autoRefill ? 1 : 0, s->lowHpBeep ? 1 : 0,
            s->fieldPoison ? 1 : 0, s->shinyAlert ? 1 : 0);
    fprintf(f, "nohms=%d\nexpshare=%d\nlevelcap=%d\nshinyodds=%d\nbossretry=%d\nhealparty=%d\nrunningshoes=%d\n",
            s->noHms ? 1 : 0, s->expShare ? 1 : 0, s->levelCap ? 1 : 0, s->shinyOdds ? 1 : 0, s->bossRetry ? 1 : 0,
            s->healParty ? 1 : 0, s->runningShoes ? 1 : 0);
    fprintf(f, "hidebattlemenu=%d\nlastball=%d\nturboa=%d\nturbob=%d\n", s->hideBattleMenu ? 1 : 0, s->lastBall ? 1 : 0,
            s->turboA ? 1 : 0, s->turboB ? 1 : 0);
    fprintf(f, "pokemonpictures=%d\nbattlefocus=%d\nitempopups=%d\nclicksound=%d\naudioeffects=%d\nlightcompanion=%d\n"
            "swapscreens=%d\nsinglescreen=%d\ntouchstretch=%d\ntabanimations=%d\njumpbattle=%d\noverlay=%d\n",
            s->pokemonPictures ? 1 : 0, s->battleFocus ? 1 : 0, s->itemPopups ? 1 : 0, s->clickSound ? 1 : 0,
            s->audioEffects ? 1 : 0, s->lightCompanion ? 1 : 0, s->swapScreens ? 1 : 0, s->singleScreen ? 1 : 0,
            s->touchStretch ? 1 : 0, s->tabAnimations ? 1 : 0, s->jumpBattle ? 1 : 0, s->overlay);
    fprintf(f, "expandoff=%d\nlang=%s\nresume=%d\ntips=%d\n", s->expandOff ? 1 : 0, pd_lang_code(s->language),
            s->autoResume ? 1 : 0, s->tips ? 1 : 0);
    for (int i = 0; i < PD_SCENES; i++) fprintf(f, "scene%d=%d\n", i, s->sceneSpeed[i]);
    if (fclose(f) != 0) {
        remove(tmp);
        return false;
    }
#if defined(__3DS__) || defined(_WIN32)
    // The SD card's rename won't replace a file: without this only the first settings.ini was ever written, and every
    // later change (THEME, DARK MODE, VIEW ...) was gone at the next start (1.6.0).
    remove(path);
#endif
    return rename(tmp, path) == 0;
}
