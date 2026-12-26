// GPL-3.0. A 3DS game's companion over the desktop core: the app's N3dsSession, N3dsBattleTaps, N3dsSpeed and the 3DS parts of
// PokeDaisyActivity (its layouts, its floating touch screen, its battle strip) - keep in sync - drawn with the DS cores'
// presentation (linux/libretro-ds/companion_ui, linux/hud.c, linux/quick_menu.c) over linux/n3ds's cart and memory readers.
#include "pk_n3ds_overlay.h"

#include "companion_ui.h"
#include "guide_view.h"
#include "layout.h"
#include "libretro.h"
#include "map_view.h"
#include "party_view.h"
#include "external.h"
#include "reader.h"
extern "C" {
#include "hud.h"
#include "pd_canvas.h"
#include "pd_game.h"
#include "pd_icon.h"
#include "pd_style.h"
#include "pd_tables.h"
#include "pd_tr.h"
#include "pd_ui.h"
#include "pd_ui_internal.h"
#include "pd_look_lend.h"
#include "quick_menu.h"
}
#include "../../linux/n3ds/external.h"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <ctime>
#include <memory>
#ifndef _WIN32
#include <sys/resource.h>
#include <unistd.h>
#endif

namespace {

int64_t now_ms()
{
    return std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();
}
int64_t wall_ms() { return (int64_t) std::time(nullptr) * 1000; }

N3dsOverlayHost host;
DsCompanionUi shell;
std::unique_ptr<N3dsCart> cart;
std::unique_ptr<N3dsExternal> external;
std::unique_ptr<N3dsReader> reader;
DsCompanion snapshot;
DsMapArt map;
std::vector<std::vector<uint32_t>> icons, itemIcons;
bool known = false; // a game the companion reads

int windowW = 0, windowH = 0; // the window's pixels
bool hostScreens = false, hostHud = false, hostCompanion = false, hostState = false;

bool companionShown = false, quickShown = false, mapStarted = false;
int quickSelected = 0, holdFrames = 0;
int hudFocus = -1, hudWild = -1, repelFull = 0;
hud_hits hudHits {};
std::string notice;
int64_t noticeUntil = 0;
int64_t now = 0, lastTick = 0, lastSample = 0, lastDraw = 0, lastNuz = 0, lastHunt = 0, lastX = -100000;
unsigned keysWas = 0, keysTaken = 0;
bool pointerWas = false;

// The picture over the game (the HUD, the battle buttons, the quick menu, a notice): one sheet over the canvas, its pixel
// [sheetK] of the window's.
std::vector<uint32_t> sheet, sheetOut;
int sheetW = 0, sheetH = 0, sheetK = 1;
bool sheetOn = false;

// The companion's window (PD_ENV_SET_COMPANION), or the whole canvas where the host can't show one.
std::vector<uint32_t> compPixels, compInner;
int compW = 0, compH = 0;
bool lookLent = false; // the host lends its MODERN drawing (pd_look_lend.h)
pd_companion compReply {};
bool compTouchWas = false, compDimHeld = false;

// A host with a second screen (PD_ENV_DUAL_SCREEN) that can show a part of the frame there (PD_ENV_SET_SECOND_FROM_FRAME):
// the top screen alone in the window, the touch screen or the companion on the other one, as the DS cores do. Without it
// (another host, SINGLE SCREEN) the layouts below are as before. companionShown then only says the keys are the companion's.
bool hostSecondFrame = false, dualOn = false, dualComp = false, dualTouchWas = false, dualFrameSent = false;
bool dualBattleTemp = false, dualBattleAsked = false; // the battle's own menu brought back over a companion left open
int dualW = 320, dualH = 240;
pd_dual_screen dualState {};
bool dual_companion_shown() { return dualOn && dualComp && !dualBattleTemp; }
bool compWindow() { return companionShown && !dualOn; } // the companion's window over the game

constexpr unsigned bit(unsigned id) { return 1u << id; }
constexpr unsigned kDpad = bit(RETRO_DEVICE_ID_JOYPAD_UP) | bit(RETRO_DEVICE_ID_JOYPAD_DOWN) |
                           bit(RETRO_DEVICE_ID_JOYPAD_LEFT) | bit(RETRO_DEVICE_ID_JOYPAD_RIGHT);

bool env(unsigned cmd, void* data) { return host.environment && host.environment(cmd, data); }
void say(const std::string& text)
{
    notice = text;
    noticeUntil = now_ms() + 2000;
}

// ---- the host's own settings behind the companion's rows, as the DS core's shell_* ----
bool ffOn = false;
bool shell_ff(bool& on, bool write)
{
    if (write) {
        if (!env(PD_ENV_SET_FAST_FORWARD, &on)) return false;
        ffOn = on;
        return true;
    }
    on = ffOn;
    return true;
}
bool shell_playback(DsPlaybackState& state, bool write)
{
    pd_playback p { state.volume, state.muted ? 1 : 0, state.ffSpeed, state.rewind ? 1 : 0, state.gameSpeed };
    if (write) return env(PD_ENV_SET_PLAYBACK, &p);
    if (!env(PD_ENV_GET_PLAYBACK, &p)) return false;
    state.volume = std::clamp(p.volume, 0, 100);
    state.ffSpeed = p.ffSpeed;
    state.muted = p.muted != 0;
    state.rewind = p.rewind != 0;
    state.gameSpeed = std::clamp(p.gameSpeed, 0, PD_GAME_SPEED_COUNT - 1);
    return true;
}
bool shell_app_prefs(DsAppPrefs& state, bool write)
{
    pd_app_prefs p { state.resume ? 1 : 0, state.tips ? 1 : 0 };
    if (write) return env(PD_ENV_SET_APP_PREFS, &p);
    if (!env(PD_ENV_GET_APP_PREFS, &p)) return false;
    state.resume = p.resume != 0;
    state.tips = p.tips != 0;
    return true;
}
bool shell_open_url(const std::string& url) { return env(PD_ENV_OPEN_URL, const_cast<char*>(url.c_str())); }
bool shell_sound(int kind) { return env(PD_ENV_PLAY_SOUND, kind < 0 ? nullptr : &kind); }

// ---- where the screens go: the app's DsLayouts.arrange with a 3DS's two shapes ----
constexpr double TOP = 5.0 / 3, TOUCH = 4.0 / 3;
int canvas_w() { return windowW; }
int canvas_h() { return shell.settings.statusBar && !compWindow() ? windowH - pd_status_bar_height(windowH) : windowH; }

DsRect box(double x, double y, double w, double h)
{
    const int left = int(std::lround(x)), top = int(std::lround(y));
    return {left, top, int(std::lround(x + w)) - left, int(std::lround(y + h)) - top};
}
DsRect fit(int w, int h, double aspect)
{
    const double bw = std::min(double(w), h * aspect), bh = bw / aspect;
    return box((w - bw) / 2, (h - bh) / 2, bw, bh);
}
bool floatingByHand = false, floatingAuto = false;

struct Places { DsRect top, touch; bool floats = false; float widen = 1; };
// One of DS LAYOUT's, or the one a 3DS game's scene asks of ONE SCREEN (the app's n3dsArrange and onN3dsScene).
Places places()
{
    const int w = canvas_w(), h = canvas_h();
    Places p;
    if (w <= 0 || h <= 0) return p;
    int mode = shell.settings.singleScreen ? int(DS_ONE) : std::clamp(shell.layout, 0, DS_LAYOUTS - 1);
    const bool swap = shell.settings.swapScreens;
    const double a = swap ? TOUCH : TOP, b = swap ? TOP : TOUCH; // the first place's screen, and the second's
    const N3dsScene scene = reader ? reader->scene : N3dsScene::Field;
    // A game the companion doesn't know tells no scene: both its screens stay on show.
    if (mode == DS_ONE && !known) mode = DS_LARGE_SMALL;
    if (mode == DS_ONE && scene == N3dsScene::Screen) mode = DS_SIDE;
    auto alone = [&](double aspect) {
        const bool expand = aspect == TOP && shell.settings.aspect == PD_ASPECT_EXPAND && double(w) / h > TOP * 1.01;
        if (expand) {
            p.widen = float(std::min(2.5, double(w) / h / TOP));
            return fit(w, h, TOP * p.widen);
        }
        return fit(w, h, aspect);
    };
    if (dualOn) { // the touch screen is on the second screen
        p.top = alone(TOP);
        return p;
    }
    DsRect first, second;
    switch (mode) {
    case DS_SIDE: {
        const double sh = std::min(double(h), w / (a + b)), tw = sh * a, sw = sh * b, x = (w - tw - sw) / 2, y = (h - sh) / 2;
        first = box(x, y, tw, sh);
        second = box(x + tw, y, sw, sh);
        break;
    }
    case DS_STACKED: {
        const double th = std::min(h / 2.0, w / std::max(a, b)), tw = th * a, sw = th * b, y = (h - th * 2) / 2;
        first = box((w - tw) / 2, y, tw, th);
        second = box((w - sw) / 2, y + th, sw, th);
        break;
    }
    case DS_LARGE_SMALL: {
        const double lw = std::min(h * a, w / 1.25), lh = lw / a, sw = std::min(w - lw, lw * 0.5), sh = sw / b;
        const double x = (w - lw - sw) / 2, y = (h - lh) / 2;
        first = box(x, y, lw, lh);
        second = box(x + lw, y + lh - sh, sw, sh);
        break;
    }
    case DS_PIP: {
        const double sw = std::min(w * 0.24, h * 0.24 * 1.6 * b), sh = sw / b, margin = h * 0.03;
        first = alone(a);
        second = box(w - margin - sw, h - margin - sh, sw, sh);
        break;
    }
    case DS_BOTTOM:
        p.touch = fit(w, h, TOUCH);
        return p;
    case DS_TOP:
        p.top = alone(TOP);
        return p;
    default: { // ONE SCREEN: the touch screen floats in over the dimmed game
        p.top = alone(TOP);
        if (floatingByHand || floatingAuto) {
            const double th = std::min(h * 0.82, w * 0.94 / TOUCH);
            p.touch = box((w - th * TOUCH) / 2, (h - th) / 2, th * TOUCH, th);
            p.floats = true;
        }
        return p;
    }
    }
    p.top = swap ? second : first;
    p.touch = swap ? first : second;
    return p;
}
Places placed;
bool one_screen() { return (shell.settings.singleScreen || shell.layout == DS_ONE) && known && !dualOn; }

// ---- the battle's buttons: the game's own touch-screen buttons pressed (N3dsBattleTaps, a step a frame) ----
struct Spot { int x, y; };
struct TapLayout {
    std::vector<Spot> actions, moves; // FIGHT, BAG, POKéMON, RUN, then the ball button where the game has one
    Spot cancel;
    std::vector<Spot> party {};       // the party screen's six places; none: no switch from the companion
    Spot plate {};                    // and its SWITCH once one is picked
};
const TapLayout XY_TAPS {{{160, 100}, {42, 212}, {282, 212}, {160, 220}}, {{76, 67}, {241, 67}, {76, 129}, {241, 129}}, {294, 217},
                         {{70, 30}, {245, 30}, {70, 90}, {245, 90}, {70, 150}, {245, 150}}, {160, 90}};
const TapLayout SM_TAPS {{{280, 115}, {35, 170}, {35, 80}, {160, 222}, {13, 13}}, {{240, 50}, {240, 100}, {240, 150}, {240, 200}}, {15, 222}};
const TapLayout* taps = &XY_TAPS;

struct Tapper {
    // Tap: until the battle leaves [state]. WaitFor: until it shows [state]. Once: one press, after the screen it's on has
    // slid in (a party screen, a place's panel).
    struct Step { enum { Tap, WaitFor, Once } kind; Spot at; pd_battle_state state; };
    std::vector<Step> steps;
    size_t step = 0;
    int tries = 0;
    int64_t since = 0;
    bool down = false;
    Spot at {};
    bool busy() const { return step < steps.size(); }
    void start(std::vector<Step> s)
    {
        steps = std::move(s);
        step = 0;
        tries = 0;
        since = 0;
        down = false;
    }
    void stop() { start({}); }
    void next() { step++; tries = 0; since = 0; down = false; }
    void tick(int64_t t, pd_battle_state state)
    {
        constexpr int64_t TAP = 110, GAP = 60, RETRY = 700, WAIT = 3000, SETTLE = 250, PARTY = 600;
        if (!busy()) return;
        if (!since) since = t;
        const Step& s = steps[step];
        if (s.kind == Step::WaitFor) {
            if (state == s.state) {
                if (!tries) { tries = 1; since = t; } // it's up: a moment to slide in
                else if (t - since >= SETTLE) next();
            } else if (t - since > WAIT) stop();
            return;
        }
        at = s.at;
        if (s.kind == Step::Once) {
            down = t - since >= PARTY && t - since < PARTY + TAP;
            if (t - since >= PARTY + TAP + GAP) next();
            return;
        }
        down = t - since < TAP;
        if (down) return;
        if (state != s.state) { next(); return; }
        if (t - since > TAP + RETRY) {
            if (++tries > 2) stop();
            else since = t;
        }
    }
} tapper;

int battleAction = 0, battleMove = 0;
pd_battle_state battleWas = PD_BATTLE_NONE;
constexpr int BALL = 4; // the ball button: Sun / Moon's own (Y), in a wild battle; it opens the game's ball panel
struct BattleButton { int x, y, w, h, id; }; // id 0-3 the actions, BALL, 10-13 the moves, 14 the way back; sheet pixels
std::vector<BattleButton> battleButtons;

pd_battle_state battle_state() { return reader ? reader->battleInput : PD_BATTLE_NONE; }
bool battle_buttons_up()
{
    return known && shell.battleStrip && one_screen() && reader->scene == N3dsScene::Battle && !companionShown && !quickShown &&
           !floatingByHand && !floatingAuto && !tapper.busy() &&
           (battle_state() == PD_BATTLE_ACTION || battle_state() == PD_BATTLE_MOVE);
}
bool ball_button() { return taps->actions.size() > BALL && reader->wild() == 1; }
void battle_press(int id)
{
    using S = Tapper::Step;
    const pd_battle_state state = battle_state();
    if (id <= BALL && state == PD_BATTLE_ACTION) {
        if (id == 3 && reader->wild() == 0) return; // no running from a trainer
        if (id == BALL && !ball_button()) return;
        tapper.start({{S::Tap, taps->actions[size_t(id)], PD_BATTLE_ACTION}});
    } else if (id >= 10 && id < 14 && state == PD_BATTLE_MOVE) {
        tapper.start({{S::Tap, taps->moves[size_t(id - 10)], PD_BATTLE_MOVE}});
    } else if (id == 14 && state == PD_BATTLE_MOVE) {
        tapper.start({{S::Tap, taps->cancel, PD_BATTLE_MOVE}});
    }
}

// The companion's BATTLE tab: its picks are the same buttons, pressed with the companion out of the way (N3dsBattleTaps).
struct N3dsBattle final : DsBattleControl {
    using S = Tapper::Step;
    static void play(std::vector<S> steps)
    {
        companionShown = false;
        tapper.start(std::move(steps));
    }
    static bool menu() { return battle_state() == PD_BATTLE_ACTION || battle_state() == PD_BATTLE_MOVE; }
    pd_battle_state state() const override { return battle_state(); }
    bool busy() const override { return tapper.busy(); }
    bool can_switch() const override { return !taps->party.empty() && reader && reader->can_switch(); }
    void action(int index) override
    {
        if (busy() || index < 0 || index > 3 || battle_state() != PD_BATTLE_ACTION) return;
        if (index == 3 && reader->wild() == 0) return;
        play({{S::Tap, taps->actions[size_t(index)], PD_BATTLE_ACTION}});
    }
    void move(int index) override
    {
        if (busy() || index < 0 || index > 3 || !menu()) return;
        std::vector<S> steps;
        if (battle_state() == PD_BATTLE_ACTION)
            steps = {{S::Tap, taps->actions[0], PD_BATTLE_ACTION}, {S::WaitFor, {}, PD_BATTLE_MOVE}};
        steps.push_back({S::Tap, taps->moves[size_t(index)], PD_BATTLE_MOVE});
        play(std::move(steps));
    }
    void switch_to(uint32_t personality, int) override
    {
        if (busy() || !can_switch()) return;
        const int place = reader->switch_slot(personality);
        if (place < 1 || place >= int(taps->party.size())) return; // 0: the one out
        std::vector<S> steps;
        if (battle_state() == PD_BATTLE_MOVE)
            steps = {{S::Tap, taps->cancel, PD_BATTLE_MOVE}, {S::WaitFor, {}, PD_BATTLE_ACTION}};
        steps.push_back({S::Tap, taps->actions[2], PD_BATTLE_ACTION});
        steps.push_back({S::WaitFor, {}, PD_BATTLE_PARTY_OPEN});
        steps.push_back({S::Once, taps->party[size_t(place)], PD_BATTLE_PARTY_OPEN});
        steps.push_back({S::Once, taps->plate, PD_BATTLE_PARTY_OPEN});
        play(std::move(steps));
    }
    void back() override
    {
        if (!busy() && battle_state() == PD_BATTLE_MOVE) play({{S::Tap, taps->cancel, PD_BATTLE_MOVE}});
    }
    // The game's ball panel has no place per ball the companion knows: its button opens the panel from the strip instead.
    bool ball_ready(const std::vector<int>&, int) const override { return false; }
    void throw_ball(const std::vector<int>&, int) override {}
} battleControl;

// ---- reading ----
std::vector<uint8_t> bossState;
bool bossArmed = false, bossLost = false, bossWasBattle = false, shinyCounted = false;
int refillKind = 0, refillPrev = 0;

void auto_refill()
{
    if (!shell.settings.autoRefill || !reader->has_refill()) return;
    const int steps = snapshot.repelSteps;
    if (steps <= 0) { refillKind = refillPrev = 0; return; }
    if (refillPrev == 0) refillKind = steps <= 100 ? 79 : steps <= 200 ? 76 : 77;
    refillPrev = steps;
    if (steps > 20 || reader->scene != N3dsScene::Field || reader->fieldHeld) return;
    auto held = [](int id) {
        return std::any_of(snapshot.bag.begin(), snapshot.bag.end(), [id](const DsItem& i) { return i.id == id && i.count > 0; });
    };
    int kind = refillKind;
    if (!held(kind)) {
        kind = 0;
        for (const int id : {79, 76, 77}) if (held(id)) { kind = id; break; }
    }
    if (!kind) return;
    const int full = kind == 79 ? 100 : kind == 76 ? 200 : 250;
    if (!reader->refill(kind, full)) return;
    refillKind = kind;
    snapshot.repelSteps = steps + full; // until the next read, so one walk never spends two
    repelFull = 0;
}

void refresh()
{
    if (!known) return;
    DsCompanion next = snapshot;
    if (!reader->sample(next)) {
        if (!snapshot.valid) return;
    } else {
        static bool fieldBag = false; // both reads on the field: a battle's bag shuffles the records as it opens
        const bool fieldNow = reader->scene == N3dsScene::Field && reader->onField, compare = fieldBag && fieldNow;
        fieldBag = fieldNow;
        if (shell.settings.itemPopups && snapshot.valid && compare)
            for (const auto& item : next.bag) {
                int old = 0;
                for (const auto& had : snapshot.bag) if (had.id == item.id) old = had.count;
                if (item.count > old) say(std::string("Got ") + external->item(item.id));
            }
        snapshot = std::move(next);
        shell.guideLoadedPage = -1;
    }
    external->champion = reader->champion;
    external->hints = !shell.settings.hideHints;
    external->islandX = reader->island ? reader->islandX : -1;
    external->islandY = reader->island ? reader->islandY : -1;
    static int language = -1, island = -1;
    if (cart->language != reader->language && reader->language) cart->set_language(reader->language);
    if (language != cart->language || (reader->island && island != reader->island)) {
        language = cart->language;
        if (reader->island) { island = reader->island; external->island = island; }
        external->refresh();
        map = external->map_art();
        shell.dexArt = external->dex_art();
        shell.dexCachedSpecies = 0;
    }
    // The map's cursor counts cells of 8; it starts on the player, and goes with them until it's moved.
    const DsMapPosition at = ds_map_position(snapshot);
    const int cellX = at.x < 0 ? -1 : at.x / 8, cellY = at.y < 0 ? -1 : at.y / 8;
    if (cellX >= 0 && (!mapStarted || (shell.mapX == snapshot.mapX && shell.mapY == snapshot.mapY))) {
        shell.mapX = cellX;
        shell.mapY = cellY;
        mapStarted = true;
    }
    snapshot.mapX = cellX;
    snapshot.mapY = cellY;
}

void refresh_battle()
{
    reader->battle_snapshot(snapshot, shell.battle);
    shell.update_battle();
    const bool inBattle = shell.battle.valid && shell.battle.inBattle;
    const auto& foe = shell.battle.battlers[PD_POS_OPPONENT_LEFT];
    if (inBattle && shell.settings.bossRetry) {
        if (shell.battle.isTrainer && !bossArmed && host.saveState) {
            n3ds_overlay_before_state();
            bossArmed = host.saveState(bossState);
        }
        bool all = !reader->party.empty();
        for (const auto& mon : reader->party) if (mon.hp > 0 && !mon.egg) all = false;
        if (bossArmed && all) bossLost = true;
    }
    if (bossWasBattle && !inBattle && bossArmed) {
        const bool lost = bossLost;
        std::vector<uint8_t> state;
        state.swap(bossState);
        bossArmed = bossLost = false;
        if (lost && host.loadState(state)) {
            n3ds_overlay_loaded();
            say(pd_tr("BOSS RETRY"));
            return;
        }
    }
    if (inBattle && !bossWasBattle && shell.settings.lastBall) {
        int balls = 0;
        for (const auto& item : snapshot.bag) if ((item.id >= 1 && item.id <= 16) || (item.id >= 492 && item.id <= 500) || item.id == 576) balls += item.count;
        if (balls == 1) say("Last ball: make it count");
    }
    bossWasBattle = inBattle;
    if (!inBattle) shinyCounted = false;
    else if (!shell.battle.isTrainer && !shinyCounted && foe.species > 0 && reader->reads_foe() && !reader->foeTeam.empty()) {
        shinyCounted = true;
        const int battleNo = shell.shinyCount + 1;
        if (shell.shiny_wild(foe.shiny)) {
            bool off = false;
            shell_ff(off, true);
            shell.ff = false;
            char text[160];
            std::snprintf(text, sizeof text, "Shiny %s after %d wild battles! Fast-forward stopped.", external->species(foe.species), battleNo);
            say(text);
        }
    }
}

void on_scene()
{
    static N3dsScene was = N3dsScene::Field;
    const pd_battle_state state = battle_state();
    const bool one = one_screen();
    const bool screen = reader->scene == N3dsScene::Battle && (state == PD_BATTLE_BAG_OPEN || state == PD_BATTLE_PARTY_OPEN);
    const bool wants = one && (reader->scene == N3dsScene::Menu || screen);
    if (wants && !floatingByHand) floatingAuto = true;
    else if (!wants) floatingAuto = false;
    if (was != reader->scene) {
        was = reader->scene;
        if (was == N3dsScene::Screen || was == N3dsScene::Battle) floatingByHand = false;
        if (was != N3dsScene::Battle) tapper.stop();
    }
    if (state != battleWas) {
        if (state == PD_BATTLE_ACTION && battleWas != PD_BATTLE_MOVE) battleAction = 0;
        battleWas = state;
    }
}

// The pace: SCENE SPEEDS with FF off, SMART's wait with it on (N3dsSpeed).
int sceneSent = -2, chipSent = -1;
void update_pace()
{
    const int chip = shell.settings.speedChip ? 1 : 0; // SPEED ON SCREEN: the host draws it
    if (shell.hasSpeedChip && chip != chipSent) {
        chipSent = chip;
        env(PD_ENV_SET_SPEED_CHIP, &chipSent);
    }
    const pd_battle_state state = battle_state();
    const bool inBattle = reader->scene == N3dsScene::Battle;
    const bool menu = reader->scene == N3dsScene::Menu || reader->scene == N3dsScene::Screen ||
                      (inBattle && (state == PD_BATTLE_BAG_OPEN || state == PD_BATTLE_PARTY_OPEN));
    bool wait = !shell.settings.ffNormal && (menu || (inBattle && (state == PD_BATTLE_ACTION || state == PD_BATTLE_MOVE)));
    env(PD_ENV_SET_FF_WAIT, &wait);
    const int scene = menu ? int(PD_SCENE_MENU) : inBattle ? int(PD_SCENE_BATTLE) : -1;
    const int pick = scene >= 0 ? shell.settings.sceneSpeed[scene] : 0;
    const int speed = pick > 0 && pick < PD_SCENE_SPEED_COUNT ? pick - 1 : -1;
    if (shell.hasSceneSpeeds && speed != sceneSent) {
        sceneSent = speed;
        env(PD_ENV_SET_SCENE_SPEED, &sceneSent);
    }
}

// ---- the sheet: HUD, battle buttons, quick menu ----
constexpr float PULLS[] = {1.0f, 1.35f, 1.75f}; // N3DS_CAMERA_PULLS
int zoom_step() { return std::clamp(shell.settings.zoom, 0, 2); }

void show_companion()
{
    quickShown = false;
    companionShown = true;
    if (dualOn) { // on the second screen, over the battle's own menu too
        dualBattleAsked = dualBattleAsked || dualBattleTemp;
        dualComp = true;
        dualBattleTemp = false;
    }
    hudFocus = -1;
    holdFrames = 0;
    refresh();
    shell.mapX = known ? snapshot.mapX : 0; // MAP opens on the player, as the app's
    shell.mapY = known ? snapshot.mapY : 0;
    shell.frame.overlay = PD_OVERLAY_NONE;
    shell.frame.moreOpened = false;
    shell.picker = -1;
}

void hud_open_target(int target)
{
    if (target == HUD_HUNT) {
        pd_hunt* h = shell.hunt_going() ? pd_hunt_active() : nullptr;
        if (h && h->method == PD_HUNT_BY_HAND) {
            pd_hunt_add(h->step > 0 ? h->step : 1);
            shell.hunt_save();
            return;
        }
    }
    show_companion();
    if (target == HUD_COMPANION || !snapshot.valid) return;
    if (target >= HUD_SLOT && target < HUD_SLOT + int(snapshot.party.size())) {
        shell.frame.tab = PD_TAB_PARTY;
        shell.selected = target - HUD_SLOT;
        shell.summary = true;
        shell.page = shell.learnRow = 0;
    } else if (target == HUD_MAP || target == HUD_MAP_BUTTON) {
        shell.frame.tab = PD_TAB_MAP;
    } else if (target == HUD_WILD) {
        shell.frame.tab = PD_TAB_GUIDE;
        shell.frame.guidePage = int(GuidePage::Here);
        shell.guideLoadedPage = -1;
        pd_ui_guide_reset(&shell.frame);
    } else if (target == HUD_BALLS || target == HUD_REPEL || target == HUD_BAG) {
        shell.frame.tab = PD_TAB_BAG;
        shell.pocket = shell.scroll = 0;
    } else if (target == HUD_HUNT) {
        shell.frame.tab = PD_TAB_HUNT;
    }
}

void blit_icon(pd_canvas* c, const std::vector<uint32_t>& art, int x, int y, int size, bool faded)
{
    for (int j = 0; j < size; ++j)
        for (int i = 0; i < size; ++i) {
            const uint32_t p = art[size_t(j * 32 / size) * 32 + size_t(i * 32 / size)];
            if (p >> 24) pd_fill(c, x + i, y + j, 1, 1, faded ? (p >> 1 & 0x7F7F7F) : p & 0xFFFFFF);
        }
}

bool hud_wanted()
{
    return known && shell.settings.hud && snapshot.valid && !compWindow() && !quickShown && reader->scene == N3dsScene::Field &&
           reader->onField && !reader->fieldHeld && !placed.floats && placed.top.w > 0;
}
// Where the HUD goes: the whole canvas over the game alone (the touch screen an inset in its corner at most), else the
// game's own picture, so a touch screen beside or under it stays clear.
DsRect hud_room()
{
    const DsRect all {0, 0, canvas_w(), canvas_h()};
    if (placed.touch.w <= 0 || placed.floats) return all;
    const DsRect &a = placed.top, &b = placed.touch;
    const bool inset = b.x >= a.x && b.y >= a.y && b.x + b.w <= a.x + a.w + 1 && b.y + b.h <= a.y + a.h + 1;
    return inset ? all : a;
}
// What the HUD shows of the save: the party, and the balls in the bag.
pd_snapshot hud_party()
{
    pd_snapshot party {};
    party.valid = true;
    party.partyCount = std::min<int>(PD_PARTY_SIZE, int(snapshot.party.size()));
    for (int i = 0; i < party.partyCount; ++i) {
        const DsMon& mon = snapshot.party[size_t(i)];
        pd_mon& out = party.party[i];
        out.species = mon.egg ? PD_SPECIES_EGG : mon.species;
        out.level = mon.level;
        out.hp = mon.hp;
        out.maxHp = mon.maxHp;
        out.status = mon.status;
    }
    party.bagOk = true;
    auto& balls = party.bag[PD_POCKET_BALLS];
    for (const DsItem& item : snapshot.bag) {
        const bool ball = (item.id >= 1 && item.id <= 16) || (item.id >= 492 && item.id <= 500) || item.id == 576 || item.id == 851;
        if (ball && balls.count < PD_POCKET_SLOTS) balls.items[balls.count++] = {uint16_t(item.id), uint16_t(item.count)};
    }
    return party;
}
// The HUD's pixel (sheetK) and its parts for the room it has: the app's full ones, or the compact ones where they don't fit.
hud_fit hud_pick()
{
    const DsRect room = hud_room();
    const bool inset = placed.touch.w > 0 && !placed.floats && room.w == canvas_w();
    struct Ask { pd_snapshot party; hud_state state; int right; bool inset; } ask {hud_party(), {}, inset ? std::max(room.w / 2, placed.touch.x) : room.w, inset};
    return hud_fit_window(room.w, room.h, shell.settings.hudSize, [](void* ctx, const hud_fit* f) {
        const Ask& a = *static_cast<const Ask*>(ctx);
        if (a.inset && !f->compact) return true; // beside the inset the buttons are the compact ones
        hud_state s = a.state;
        s.compact = f->compact;
        return hud_ds_crowded(&a.party, &s, &shell.settings, a.right / f->px);
    }, &ask);
}
void draw_hud(pd_canvas* c, bool compact)
{
    const pd_snapshot party = hud_party();
    const int steps = snapshot.repelSteps;
    if (!steps) repelFull = 0;
    else if (steps > repelFull) repelFull = hud_repel_full(steps);
    const DsGuideHere here = external->here(snapshot.map);
    hudWild = here.count > 0 ? 0 : -1;
    std::vector<int> counted;
    for (int i = 0; i < here.count; ++i) {
        const int id = external->key() ? cart->plain_id(here.entries[i].species) : 0;
        if (!id || std::find(counted.begin(), counted.end(), id) != counted.end()) continue;
        counted.push_back(id);
        if (size_t(id) >= snapshot.dexCaught.size() || !snapshot.dexCaught[size_t(id)]) ++hudWild;
    }
    hud_state state {steps, repelFull, false, hudWild, hudFocus};
    state.compact = compact;
    state.repelItem = 79;
    const pd_hunt* h = !(shell.settings.hudHidden >> PD_HUD_HUNT & 1) && shell.hunt_going() ? pd_hunt_active() : nullptr;
    state.hunting = h != nullptr;
    state.huntCount = h ? h->count : 0;
    state.huntTarget = h ? h->target : 0;
    const int odds = h ? pd_hunt_odds_of(h) : 0;
    state.huntChance = h && odds > 0 ? int(pd_hunt_chance_by(h->count, odds) * 100) : -1;
    // PICTURE IN PICTURE: the buttons keep clear of the inset in the corner.
    int right = c->w;
    if (placed.touch.w > 0 && !placed.floats && hud_room().w == canvas_w()) right = std::max(c->w / 2, placed.touch.x / sheetK);
    static const pd_snapshot* drawn;
    drawn = &party;
    hud_ds_draw(c, &party, &state, &shell.settings, nullptr,
                [](pd_canvas* canvas, void*, const pd_mon* mon, int x, int y, bool faded) {
                    const int slot = int(mon - drawn->party);
                    if (slot < 0 || slot >= int(snapshot.party.size())) return;
                    const DsMon& m = snapshot.party[size_t(slot)];
                    const int id = m.egg ? external->egg_icon() : m.species;
                    if (id >= 0 && size_t(id) < icons.size() && icons[size_t(id)].size() == 1024)
                        blit_icon(canvas, icons[size_t(id)], x, y, 32, faded);
                },
                [](pd_canvas* canvas, int id, int x, int y) {
                    if (id < 0 || size_t(id) >= itemIcons.size() || itemIcons[size_t(id)].size() != 1024) return false;
                    blit_icon(canvas, itemIcons[size_t(id)], x, y, PD_ITEM_ICON, false);
                    return true;
                },
                79, shell.hudMinimal, right, &hudHits, &ds_party_palette(DsGame::N3ds));
    const DsMapPosition at = ds_map_position(snapshot);
    if (!shell.hudMinimal && !(shell.settings.hudHidden & (1 << PD_HUD_MAP)) && !map.background.empty() && at.x >= 0 && at.y >= 0)
        hud_ds_minimap_parts(c, &shell.settings, &state, external->place(snapshot.map),
                       [](pd_canvas* canvas, int x, int y, int w, int hh) { ds_draw_minimap(canvas, snapshot, map, x, y, w, hh); },
                       &hudHits);
    hud_focus_draw(c, &hudHits, hudFocus);
    if (hudHits.n <= 0) hudFocus = -1;
}

uint32_t shade(uint32_t c, int pct)
{
    auto part = [&](int s) { return uint32_t(std::clamp(int(c >> s & 0xFF) * pct / 100, 0, 255)) << s; };
    return part(16) | part(8) | part(0);
}
// A key of the app's: a dark outline, a thin white ring, the face in two tones.
void key_face(pd_canvas* c, int x, int y, int w, int h, uint32_t face, bool lit)
{
    pd_round_rect(c, x, y, w, h, 4, lit ? 0xF07030 : 0x283038);
    pd_round_rect(c, x + 2, y + 2, w - 4, h - 4, 3, 0xF8F8F8);
    pd_round_rect(c, x + 3, y + 3, w - 6, h - 6, 2, shade(face, 82));
    pd_round_rect(c, x + 3, y + 3, w - 6, (h - 6) * 55 / 100, 2, face);
}
void text_centred(pd_canvas* c, int x, int y, int w, const char* text, uint32_t ink, uint32_t shadow)
{
    const int tw = std::min(w, pd_text_width(text));
    pd_text_fit(c, x + (w - tw) / 2, y, w, text, ink, shadow);
}
// The battle's commands and moves down the right side of the picture, over the game's own box (the app's strip).
void draw_battle_buttons(pd_canvas* c)
{
    battleButtons.clear();
    const pd_battle_mon& me = shell.battle.battlers[PD_POS_PLAYER_LEFT];
    const pd_battle_mon& foe = shell.battle.battlers[PD_POS_OPPONENT_LEFT];
    if (battle_state() == PD_BATTLE_ACTION) {
        static const uint32_t faces[4] = {0xE05048, 0xE0A028, 0x48A048, 0x4080D0};
        const char* names[4] = {"FIGHT", "BAG", "POKéMON", "RUN"};
        const bool trainer = reader->wild() == 0;
        const int w = 76, h = 24, gap = 4, x = c->w - 2 * w - gap - 6, y = c->h - 2 * h - gap - 6;
        for (int i = 0; i < 4; ++i) {
            const int bx = x + (i & 1) * (w + gap), by = y + (i >> 1) * (h + gap);
            const bool off = i == 3 && trainer;
            key_face(c, bx, by, w, h, off ? 0x808890 : faces[i], i == battleAction);
            text_centred(c, bx + 4, by + (h - 16) / 2, w - 8, pd_tr(names[i]), 0xF8F8F8, 0x303030);
            battleButtons.push_back({bx, by, w, h, i});
        }
        if (ball_button()) { // left of FIGHT, the ball's own icon on it and its Y
            const int bx = x - h - 10, by = y;
            key_face(c, bx, by, h + 6, h, 0x4060A8, battleAction == BALL);
            ui_ball(c, bx + 5, by + (h - 8) / 2, true);
            pd_text(c, bx + 18, by + (h - 16) / 2, "Y", 0xF8F8F8, 0x303030);
            battleButtons.push_back({bx, by, h + 6, h, BALL});
        }
        return;
    }
    const int w = 116, h = 34, gap = 4, x = c->w - 2 * w - gap - 6, y = c->h - 2 * h - gap - 6;
    for (int i = 0; i < 4; ++i) {
        const int id = me.moves[i];
        if (!id) continue;
        const int bx = x + (i & 1) * (w + gap), by = y + (i >> 1) * (h + gap);
        const int type = external->move_type(id);
        key_face(c, bx, by, w, h, 0xF8F4E8, i == battleMove);
        pd_fill(c, bx + 5, by + 5, 4, h - 10, ui_type_color(type));
        pd_text_fit(c, bx + 12, by + 2, w - 18, external->move(id), 0x383838, 0xD0D0C8);
        int pct = 100;
        if (type >= 0 && foe.species && external->move_power(id) > 0) pct = pd_type_multiplier_pct(nullptr, type, foe.type1, foe.type2);
        if (shell.settings.hideHints || pct == 100 || external->move_power(id) <= 0)
            ui_game_tag(c, bx + 12, by + h - 16, pd_type_name(nullptr, type), ui_type_color(type), 0xF8F8F8, 0);
        else ui_matchup_tag(c, bx + 12, by + h - 16, nullptr, type, pct);
        char pp[12];
        std::snprintf(pp, sizeof pp, "PP %d", me.pp[i]);
        pd_text(c, bx + w - 8 - pd_text_width(pp), by + h - 18, pp, me.pp[i] ? 0x484848 : 0xD03020, 0xD0D0C8);
        battleButtons.push_back({bx, by, w, h, 10 + i});
    }
    const int bw = 40, bh = 20, bx = x - bw - gap, by = c->h - bh - 6;
    key_face(c, bx, by, bw, bh, 0x4878C8, battleMove == 4);
    text_centred(c, bx + 3, by + 2, bw - 6, pd_tr("BACK"), 0xF8F8F8, 0x303030);
    battleButtons.push_back({bx, by, bw, bh, 14});
}

int quick_items(quick_item* items)
{
    int n = 0;
    if (one_screen()) items[n++] = {QUICK_HUD, false, floatingByHand || floatingAuto, nullptr, 0, 0, "TOUCH"};
    int op = 0;
    const bool exists = hostState && env(PD_ENV_HOST_STATE, &op);
    if (hostState) {
        items[n++] = {QUICK_SAVE_STATE, false, false, nullptr, 0, 0, nullptr};
        items[n++] = {QUICK_LOAD_STATE, false, false, exists ? nullptr : "No state saved yet", 0, 0, nullptr};
    }
    items[n++] = {QUICK_FF, false, ffOn, nullptr, 0, 0, nullptr};
    items[n++] = {QUICK_COMPANION, false, false, nullptr, 0, 0, nullptr};
    return n;
}
void dual_release_touch()
{
    if (dualTouchWas && dual_companion_shown()) shell.touch(0, 0, false);
    dualTouchWas = false;
}
// The second screen's COMPANION / GAME SCREEN: the companion there, or the touch screen back.
void dual_toggle()
{
    dual_release_touch();
    if (dual_companion_shown()) {
        dualComp = dualBattleTemp = false;
        companionShown = false;
    } else {
        dualBattleAsked = dualBattleTemp;
        dualComp = true;
        dualBattleTemp = false;
        refresh();
        shell.mapX = known ? snapshot.mapX : 0;
        shell.mapY = known ? snapshot.mapY : 0;
    }
}
void toggle_touch()
{
    if (dualOn) { dual_toggle(); return; }
    if (!one_screen()) return;
    const bool up = floatingByHand || floatingAuto;
    floatingByHand = !up;
    floatingAuto = false;
}
void quick_activate()
{
    quick_item items[8] {};
    const int n = quick_items(items);
    quickSelected = std::clamp(quickSelected, 0, n - 1);
    const quick_item& item = items[quickSelected];
    if (item.why) return;
    quickShown = false;
    int op = item.action == QUICK_SAVE_STATE ? 1 : 2;
    switch (item.action) {
    case QUICK_HUD: toggle_touch(); break;
    case QUICK_SAVE_STATE:
    case QUICK_LOAD_STATE: env(PD_ENV_HOST_STATE, &op); break; // the host says how it went
    case QUICK_FF: {
        bool on = !ffOn;
        say(shell_ff(on, true) ? (on ? "Fast forward on" : "Fast forward off") : "Fast forward unavailable");
        break;
    }
    case QUICK_COMPANION: show_companion(); break;
    default: break;
    }
}
void zoom_next()
{
    char text[48];
    if (reader && reader->scene == N3dsScene::Battle) {
        shell.battleZoom = (shell.battleZoom + 1) % 3;
        std::snprintf(text, sizeof text, "%s: %s", pd_tr("BATTLE ZOOM"), shell.row_value(DsCompanionUi::BattleZoom).c_str());
    } else if (reader && reader->has_camera()) {
        shell.settings.zoom = (zoom_step() + 1) % 3;
        std::snprintf(text, sizeof text, "%s: %s", pd_tr("ZOOM"), shell.row_value(DsCompanionUi::Zoom).c_str());
    } else return;
    shell.save();
    say(text);
}

// FPS / CPU, counted over a second.
int perfFrames = 0, perfTenths = 0, perfCpu = 0;
int64_t perfAt = 0;
double perfUsed = 0;
double cpu_seconds()
{
#ifdef _WIN32
    return double(std::clock()) / CLOCKS_PER_SEC;
#else
    rusage u {};
    getrusage(RUSAGE_SELF, &u);
    return double(u.ru_utime.tv_sec + u.ru_stime.tv_sec) + double(u.ru_utime.tv_usec + u.ru_stime.tv_usec) / 1e6;
#endif
}
void perf_tick()
{
    ++perfFrames;
    if (now - perfAt < 1000) return;
    const double used = cpu_seconds(), seconds = double(now - perfAt) / 1000;
#ifdef _WIN32
    const double cores = std::getenv("NUMBER_OF_PROCESSORS") ? std::max(1, std::atoi(std::getenv("NUMBER_OF_PROCESSORS"))) : 1;
#else
    const double cores = double(std::max(1L, sysconf(_SC_NPROCESSORS_ONLN)));
#endif
    if (perfAt && seconds < 2) {
        perfTenths = int(perfFrames * 10 / seconds + 0.5);
        perfCpu = std::clamp(int((used - perfUsed) * 100 / seconds / cores + 0.5), 0, 100);
    }
    perfAt = now;
    perfUsed = used;
    perfFrames = 0;
}

void draw_label(pd_canvas* c, int x, int y, const char* text)
{
    const int w = pd_text_width(text) + 16;
    pd_round_rect(c, x, y, w, 22, 4, 0x182028);
    pd_round_rect(c, x + 2, y + 2, w - 4, 18, 3, 0xF8F8F8);
    pd_round_rect(c, x + 3, y + 3, w - 6, 16, 2, 0x283848);
    pd_text(c, x + 8, y + 3, text, 0xF8F8F8, 0x101820);
}

void draw_sheet()
{
    sheetOn = false;
    battleButtons.clear();
    const bool hud = hud_wanted(), battle = battle_buttons_up(), told = now < noticeUntil;
    if (!hud) { hudHits.n = 0; if (!compWindow()) hudFocus = -1; }
    if (compWindow() || !(hud || battle || quickShown || told || shell.settings.showPerf)) return;
    const int w = canvas_w(), h = canvas_h();
    if (w <= 0 || h <= 0) return;
    static quick_item items[8];
    const int count = quickShown ? quick_items(items) : 0;
    // SIZE: the pixel of what isn't the HUD (the battle's buttons, a notice) against the window's height; the HUD's own is
    // hud_pick's.
    const int size = shell.settings.hudSize;
    int k = quickShown ? std::max(1, (h + 180) / 360)
                       : std::max(1, int(h / (size == PD_HUD_LARGE ? 190.0 : size == PD_HUD_NORMAL ? 250.0 : 340.0) + 0.5));
    hud_fit fit {};
    if (hud && !quickShown) {
        fit = hud_pick();
        k = fit.px;
    }
    for (;; --k) {
        sheetK = std::max(1, k);
        sheetW = w / sheetK;
        sheetH = h / sheetK;
        sheet.assign(size_t(sheetW) * sheetH, QUICK_CLEAR);
        pd_canvas c;
        pd_canvas_init(&c, sheetW, sheetH, sheet.data());
        if (quickShown) {
            pd_game presentation {};
            quick_set_grid(shell.settings.quickGrid != 0);
            quickSelected = std::clamp(quickSelected, 0, std::max(0, count - 1));
            if (!quick_draw(&c, &presentation, items, count, quickSelected, shell.settings.hudLook) && k > 1) continue;
        } else {
            if (hud) {
                const DsRect room = hud_room();
                const int rx = room.x / sheetK, ry = room.y / sheetK, rw = std::min(sheetW - rx, room.w / sheetK), rh = std::min(sheetH - ry, room.h / sheetK);
                static std::vector<uint32_t> part;
                part.assign(size_t(rw) * rh, QUICK_CLEAR);
                pd_canvas own;
                pd_canvas_init(&own, rw, rh, part.data());
                draw_hud(&own, fit.compact);
                for (int y = 0; y < rh; ++y) std::copy_n(&part[size_t(y) * rw], rw, &sheet[size_t(y + ry) * sheetW + rx]);
                for (int i = 0; i < hudHits.n; ++i) { hudHits.at[i].x += rx; hudHits.at[i].y += ry; }
            }
            if (battle) draw_battle_buttons(&c);
        }
        if (told) draw_label(&c, std::max(2, (sheetW - pd_text_width(notice.c_str()) - 16) / 2), 6, notice.c_str());
        if (shell.settings.showPerf && !quickShown) {
            char text[48];
            std::snprintf(text, sizeof text, "%d.%d FPS  CPU %d%%", perfTenths / 10, perfTenths % 10, perfCpu);
            draw_label(&c, 4, told ? 30 : 4, text);
        }
        break;
    }
    // ARGB, alpha 0 clear: the 24-bit colours most pieces draw in are opaque.
    sheetOut.resize(sheet.size());
    for (size_t i = 0; i < sheet.size(); ++i) {
        const uint32_t p = sheet[i];
        sheetOut[i] = p == QUICK_CLEAR ? 0 : p >> 24 ? p : p | 0xFF000000u;
    }
    sheetOn = true;
}

// [fine]: pixels a unit (the host's MODERN drawing on for this picture: pd_look_lend.h).
void draw_companion(int w, int h, bool padded, int fine = 1)
{
    const int pad = padded ? PD_COMPANION_PAD : 0, iw = w - 2 * pad, ih = h - 2 * pad, f2 = fine * fine;
    compPixels.assign(size_t(w) * h * f2, 0xFF000000u);
    compInner.assign(size_t(iw) * ih * f2, 0xFF000000u);
    pd_canvas outer, inner;
    pd_canvas_init_scaled(&outer, w, h, compPixels.data(), fine);
    pd_canvas_init_scaled(&inner, iw, ih, compInner.data(), fine);
    if (fine > 1) pd_modern_suspend(false);
    if (padded) {
        shell.backdropFrame = &outer;
        shell.backdropX = shell.backdropY = pad;
    }
    shell.draw(&inner, snapshot, known, map, icons);
    shell.backdropFrame = nullptr;
    pd_canvas_copy(&outer, pad, pad, &inner, 0, 0, iw, ih);
    if (padded) pd_window_edge(&outer, pd_cur->title, pd_cur->titleCount, 4);
    if (fine > 1) {
        pd_modern_suspend(true);
        pd_look_apply(nullptr, nullptr);
    }
    for (uint32_t& p : compPixels) p |= 0xFF000000u;
}

// The mouse: whose it is, and what it does there. True when the game's touch screen must not see it.
bool pointer(const N3dsInput& in)
{
    const bool press = in.pointerDown && !pointerWas, down = in.pointerDown;
    pointerWas = down;
    if (compWindow()) {
        const bool on = compReply.ptr_valid && compReply.ptr_down;
        if (on && !compTouchWas && !compDimHeld && !compReply.ptr_inside) {
            compDimHeld = true;
            companionShown = false;
        } else if (on && !compDimHeld) {
            shell.touch(compReply.ptr_x - PD_COMPANION_PAD, compReply.ptr_y - PD_COMPANION_PAD, true);
            compTouchWas = true;
        } else if (!on && compTouchWas) {
            shell.touch(compReply.ptr_x - PD_COMPANION_PAD, compReply.ptr_y - PD_COMPANION_PAD, false);
            compTouchWas = false;
        }
        if (!on) compDimHeld = false;
        if (in.wheel) shell.wheel(in.wheel);
        return true;
    }
    if (compDimHeld) {
        if (!down) compDimHeld = false;
        return true;
    }
    const int x = in.pointerX / std::max(1, sheetK), y = in.pointerY / std::max(1, sheetK);
    if (quickShown) {
        if (press) {
            const int tile = quick_hit(x, y);
            if (tile >= 0) { quickSelected = tile; quick_activate(); }
            else quickShown = false;
            compDimHeld = true; // this press was the menu's
        }
        return true;
    }
    // The floating touch screen is over everything: a press beside it closes it (the X menu and a battle's own pages close
    // with B, which goes to the game: the app's tap on the dim).
    if (placed.floats) {
        if (press && !placed.touch.contains(in.pointerX, in.pointerY)) {
            if (floatingByHand) floatingByHand = false;
            compDimHeld = true;
            return true;
        }
        return false;
    }
    if (press && sheetOn) {
        for (const BattleButton& b : battleButtons)
            if (x >= b.x && y >= b.y && x < b.x + b.w && y < b.y + b.h) {
                battle_press(b.id);
                compDimHeld = true;
                return true;
            }
        for (int i = 0; i < hudHits.n; ++i) {
            const auto& at = hudHits.at[i];
            if (x >= at.x && y >= at.y && x < at.x + at.w && y < at.y + at.h) {
                hud_open_target(at.id);
                compDimHeld = true;
                return true;
            }
        }
    }
    return false;
}

// The keys: what the companion, the quick menu, the HUD's cursor and the battle buttons take. Gives back the ones the game
// doesn't get.
unsigned take_keys(unsigned keys)
{
    const unsigned pressed = keys & ~keysWas;
    keysWas = keys;
    auto hit = [&](int id) { return id >= 0 && (pressed & bit(unsigned(id))) != 0; };
    const int companionKey = int(shell.companion_id()), screenKey = shell.screen_id(), hudKey = shell.hud_id();
    const unsigned all = 0xFFFF;
    if (hit(RETRO_DEVICE_ID_JOYPAD_R3)) { zoom_next(); return bit(RETRO_DEVICE_ID_JOYPAD_R3); }
    if (hit(RETRO_DEVICE_ID_JOYPAD_L3) && !companionShown) {
        quickShown = !quickShown;
        quickSelected = 0;
        hudFocus = -1;
        return all;
    }
    const int dx = int(hit(RETRO_DEVICE_ID_JOYPAD_RIGHT)) - int(hit(RETRO_DEVICE_ID_JOYPAD_LEFT));
    const int dy = int(hit(RETRO_DEVICE_ID_JOYPAD_DOWN)) - int(hit(RETRO_DEVICE_ID_JOYPAD_UP));
    if (companionShown) {
        if (hit(companionKey) || shell.control(pressed)) companionShown = false;
        return all;
    }
    if (quickShown) {
        if (hit(RETRO_DEVICE_ID_JOYPAD_B) || hit(companionKey)) { quickShown = false; return all; }
        quick_item items[8] {};
        const int n = quick_items(items);
        if (dx || dy) quickSelected = quick_step(n, quickSelected, dx, dy, sheetW, sheetH);
        if (hit(RETRO_DEVICE_ID_JOYPAD_A)) quick_activate();
        return all;
    }
    if (hudFocus >= 0) {
        if (hit(RETRO_DEVICE_ID_JOYPAD_A)) { const int target = hudFocus; hudFocus = -1; hud_open_target(target); }
        else if (hit(RETRO_DEVICE_ID_JOYPAD_B) || hit(hudKey)) hudFocus = -1;
        else if (dx || dy) hudFocus = hud_step(&hudHits, hudFocus, dx, dy);
        return all;
    }
    if (hit(hudKey) && hudHits.n > 0) { hudFocus = hud_first(&hudHits); return all; }
    // The companion's button: a tap opens it, held for a moment the quick menu.
    // (Counted from a press of its own: the one that closed the companion is still down for a few frames.)
    if (keys & bit(unsigned(companionKey))) {
        if ((hit(companionKey) || holdFrames > 0) && ++holdFrames == 24) {
            quickShown = true;
            quickSelected = 0;
            return all;
        }
    } else {
        if (holdFrames > 0 && holdFrames < 24) { holdFrames = 0; show_companion(); return all; }
        holdFrames = 0;
    }
    unsigned taken = bit(unsigned(companionKey));
    if (screenKey >= 0) {
        taken |= bit(unsigned(screenKey));
        if (hit(screenKey)) toggle_touch();
    }
    if (battle_buttons_up()) {
        const bool moves = battle_state() == PD_BATTLE_MOVE;
        const pd_battle_mon& me = shell.battle.battlers[PD_POS_PLAYER_LEFT];
        if (moves) {
            int to = battleMove;
            if (to == 4) { if (dx > 0 || dy < 0) to = me.moves[2] ? 2 : 0; }
            else if (dx > 0) to |= 1;
            else if (dx < 0) to = to & 1 ? to & ~1 : 4;
            else if (dy > 0) to |= 2;
            else if (dy < 0) to &= ~2;
            if (to == 4 || me.moves[to]) battleMove = to;
            if (hit(RETRO_DEVICE_ID_JOYPAD_A)) battle_press(10 + battleMove);
            else if (hit(RETRO_DEVICE_ID_JOYPAD_B)) battle_press(14);
        } else {
            if (battleAction == BALL) { if (dx > 0) battleAction = 0; else if (dy > 0) battleAction = 2; }
            else if (dx < 0 && battleAction == 0 && ball_button()) battleAction = BALL;
            else {
                if (dx) battleAction = (battleAction & ~1) | (dx > 0);
                if (dy) battleAction = (battleAction & 1) | (dy > 0 ? 2 : 0);
            }
            if (hit(RETRO_DEVICE_ID_JOYPAD_A)) battle_press(battleAction);
            else if (hit(RETRO_DEVICE_ID_JOYPAD_Y) && ball_button()) battle_press(BALL);
            if (ball_button()) taken |= bit(RETRO_DEVICE_ID_JOYPAD_Y);
        }
        taken |= kDpad | bit(RETRO_DEVICE_ID_JOYPAD_A) | bit(RETRO_DEVICE_ID_JOYPAD_B);
    } else if (tapper.busy()) {
        taken |= kDpad | bit(RETRO_DEVICE_ID_JOYPAD_A) | bit(RETRO_DEVICE_ID_JOYPAD_B);
    }
    return taken;
}

int64_t inputAt = 0;

} // namespace

void n3ds_overlay_load(const char* cartPath, const char* saveDir, N3dsOverlayHost h)
{
    n3ds_overlay_close();
    host = std::move(h);
    now = now_ms();
    pd_hud hp {};
    hp.active = PD_ENV_PROBE;
    hostHud = env(PD_ENV_SET_HUD, &hp) && hp.active == 1;
    pd_companion cp {};
    cp.active = PD_ENV_PROBE;
    hostCompanion = env(PD_ENV_SET_COMPANION, &cp) && cp.active == 1;
    pd_screens none {};
    none.count = PD_ENV_PROBE;
    hostScreens = env(PD_ENV_SET_SCREENS, &none) && none.count == 0;
    hostState = env(PD_ENV_HOST_STATE, nullptr);
    hostSecondFrame = env(PD_ENV_SET_SECOND_FROM_FRAME, nullptr);

    cart = std::make_unique<N3dsCart>();
    known = cartPath && cart->open(cartPath);
    if (known) {
        external = std::make_unique<N3dsExternal>(*cart);
        reader = std::make_unique<N3dsReader>(*cart, N3dsMemory {host.read, host.write});
        known = reader->known();
    }
    if (known) {
        external->refresh();
        icons = cart->species_icons();
        itemIcons = cart->item_icons();
        map = external->map_art();
        taps = cart->title == N3dsTitle::Sun || cart->title == N3dsTitle::Moon || cart->title == N3dsTitle::UltraSun || cart->title == N3dsTitle::UltraMoon ? &SM_TAPS : &XY_TAPS;
        shell.gameId = std::string("3ds-") + external->key();
        ds_hunt_hooks(DsGame::N3ds, &icons);
    }
    // What this core can do of the companion's SETTINGS (the app's N3DS_ABSENT_ROWS leave the rest out).
    shell.hasExpand = true;
    shell.expandZoom = known && reader->has_camera();
    shell.hasBattleZoom = known;
    shell.hasAutoBattles = shell.hasCpuBoost = shell.hasExpShare = shell.hasSmooth = false;
    shell.hasBattleStrip = known;
    shell.hasAutoRefill = known && reader->has_refill();
    shell.hasStatusBar = shell.hasPerf = shell.hasFfAudio = true;
    shell.hasPenSpeed = false;
    shell.hasOneTap = true; // the BATTLE tab picks through the touch screen (N3dsBattle)
    shell.hasLookAround = known && reader->has_camera();
    shell.hasCompanionView = false;
    shell.hasDsResolution = host.vulkan;
    shell.hasShinyAlert = known && reader->reads_foe();
    shell.hasSpeedChip = env(PD_ENV_SET_SPEED_CHIP, nullptr);
    shell.hasSceneSpeeds = known && env(PD_ENV_SET_SCENE_SPEED, nullptr);
    shell.folder = "pokedaisy-3ds";
    shell.dsResolution = 1; // 2x until the player picks: a small cost, and a window is never 400 pixels wide
    shell.init(saveDir ? saveDir : "", 0, true);
    shell.playbackFn = shell_playback;
    shell_playback(shell.playback, false);
    shell.settings.gameSpeed = shell.playback.gameSpeed;
    shell.ffFn = shell_ff;
    shell.appPrefsFn = shell_app_prefs;
    shell.sync_app_prefs();
    shell.openUrlFn = shell_open_url;
    shell.hasLinks = env(PD_ENV_OPEN_URL, nullptr);
    shell.soundFn = shell_sound;
    shell.hasSound = shell_sound(-1);
    shell.set_game(known ? DsGame::N3ds : DsGame::Unsupported);
    shell.battleControl = known ? &battleControl : nullptr; // after init, which starts the shell over
    if (known) shell.dexArt = external->dex_art();
    if (std::getenv("PD_N3DS_OVERLAY"))
        std::fprintf(stderr, "3DS companion: %s, icons %zu, map %dx%d, screens %d hud %d window %d\n",
                     known ? external->key() : "no game", icons.size(), map.width, map.height, hostScreens, hostHud, hostCompanion);
}

void n3ds_overlay_close()
{
    pd_look_lend_end(&lookLent);
    if (shell.hunt_available()) shell.hunt_save();
    companionShown = quickShown = false;
    floatingByHand = floatingAuto = false;
    dualOn = dualComp = dualTouchWas = dualFrameSent = dualBattleTemp = dualBattleAsked = false;
    tapper.stop();
    snapshot = DsCompanion {};
    mapStarted = false;
    map = DsMapArt {};
    icons.clear();
    itemIcons.clear();
    ds_hunt_hooks(DsGame::Unsupported, nullptr);
    reader.reset();
    external.reset();
    cart.reset();
    known = false;
    hudHits.n = 0;
    hudFocus = -1;
    keysWas = keysTaken = 0;
    lastTick = lastSample = lastDraw = 0;
    sceneSent = -2;
    chipSent = -1;
    ffOn = false;
    bossState.clear();
    bossArmed = bossLost = bossWasBattle = false;
    noticeUntil = 0;
    shell = DsCompanionUi {};
}

void n3ds_overlay_window(int w, int h)
{
    windowW = w;
    windowH = h;
    compW = compH = 0;
    if (hostCompanion && !pd_companion_size(w, h, 640, 480, &compW, &compH)) {
        // A small window (a handheld's): the companion at the largest whole scale that leaves it 320 x 240.
        const int s = std::max(1, std::min(w / (320 + 2 * PD_COMPANION_PAD), h / (240 + 2 * PD_COMPANION_PAD)));
        compW = std::min(w / s, 640);
        compH = std::min(h / s, 480);
    }
}

void n3ds_overlay_dual()
{
    pd_dual_screen d {};
    d.set_single = shell.second.wantSingle;
    d.set_swap = shell.second.wantSwap;
    const bool was = dualOn, ok = hostSecondFrame && env(PD_ENV_DUAL_SCREEN, &d);
    dualOn = ok && d.enabled != 0;
    dualState = d;
    shell.second = {ok && d.has_dual != 0, dualOn, d.single_screen != 0, d.swap_screens != 0, -1, -1};
    if (dualOn) {
        pd_second_canvas(d.screen_w, d.screen_h, 640, 480, &dualW, &dualH);
        if (!was) floatingByHand = floatingAuto = false;
        if (companionShown) dualComp = true; // a companion open in the window moves over
        if (d.toggle_companion) dual_toggle();
        const bool battle = known && reader->scene == N3dsScene::Battle;
        if (!battle) dualBattleAsked = false;
        // The battle's own menu is on the touch screen: it comes back over a companion left open, until it's asked for.
        const bool menu = battle_state() == PD_BATTLE_ACTION || battle_state() == PD_BATTLE_MOVE;
        const bool temp = dualComp && !companionShown && !dualBattleAsked && battle && menu;
        if (temp != dualBattleTemp) dual_release_touch();
        dualBattleTemp = temp;
    } else if (was) {
        if (dualTouchWas && dualComp && !dualBattleTemp) shell.touch(0, 0, false);
        dualTouchWas = dualComp = dualBattleTemp = dualFrameSent = false;
        pd_second_frame off {};
        env(PD_ENV_SET_SECOND_FROM_FRAME, &off);
        pd_second_screen none {};
        env(PD_ENV_SET_SECOND_SCREEN, &none);
    }
}

int n3ds_overlay_resolution()
{
    if (!host.vulkan) return 1;
    return std::clamp(shell.dsResolution, 0, 7) + 1;
}

N3dsGameInput n3ds_overlay_input(const N3dsInput& in)
{
    now = now_ms();
    const bool menu = companionShown || quickShown || hudFocus >= 0;
    const bool mouseTaken = pointer(in);
    // A key held while something else had it stays away from the game until it's let go.
    keysTaken &= in.keys;
    keysTaken |= take_keys(in.keys) & in.keys;
    N3dsGameInput out;
    out.keys = in.keys & ~keysTaken;
    if (out.keys & bit(RETRO_DEVICE_ID_JOYPAD_X) && !menu) lastX = now;
    const bool sticks = !companionShown && !quickShown && hudFocus < 0 && !battle_buttons_up() && !tapper.busy();
    if (sticks) {
        out.leftX = in.leftX;
        out.leftY = in.leftY;
        out.rightX = in.rightX;
        out.rightY = in.rightY;
    }
    // AUTO-RUN: B held with the circle pad on the field (Omega Ruby / Alpha Sapphire and Sun / Moon run with it).
    const bool field = known && reader->scene == N3dsScene::Field && reader->onField;
    if (shell.autoRun && field && sticks && (out.keys & kDpad || std::abs(out.leftX) + std::abs(out.leftY) > 0x3000) &&
        !(out.keys & bit(RETRO_DEVICE_ID_JOYPAD_A)))
        out.keys |= bit(RETRO_DEVICE_ID_JOYPAD_B);
    // The field camera: ZOOM's distance, LOOK AROUND's right stick, and the circle pad turned with it.
    if (known && reader->has_camera()) {
        const float dt = inputAt ? std::clamp(float(now - inputAt) / 1000.0f, 0.0f, 0.1f) : 0;
        const bool look = shell.lookAround && field && sticks;
        const float turn = reader->camera(field ? PULLS[zoom_step()] : 1.0f, look ? float(in.rightX) / 0x7FFF : 0,
                                          look ? float(in.rightY) / 0x7FFF : 0, dt);
        if (look) out.rightX = out.rightY = 0;
        if (turn != 0 && (out.leftX || out.leftY)) {
            const double a = -turn * M_PI / 180; // the app's STICK_TURN_SIGN
            const double x = out.leftX, y = out.leftY;
            out.leftX = int(std::clamp(x * std::cos(a) - y * std::sin(a), -32767.0, 32767.0));
            out.leftY = int(std::clamp(x * std::sin(a) + y * std::cos(a), -32767.0, 32767.0));
        }
    }
    inputAt = now;
    if (tapper.busy()) {
        tapper.tick(now, battle_state());
        out.touch = tapper.busy() && tapper.down;
        out.touchX = tapper.at.x;
        out.touchY = tapper.at.y;
    } else if (!mouseTaken && in.pointerDown && placed.touch.contains(in.pointerX, in.pointerY)) {
        out.touch = true;
        out.touchX = (in.pointerX - placed.touch.x) * 320 / placed.touch.w;
        out.touchY = (in.pointerY - placed.touch.y) * 240 / placed.touch.h;
    }
    // The second screen: the game's touch screen there, or the companion's taps and wheel.
    if (dualOn) {
        const bool on = dualState.ptr_down && (dualState.ptr_inside || dualTouchWas);
        if (dual_companion_shown()) {
            const int x = std::clamp(dualState.ptr_x * dualW / 65536, 0, dualW - 1);
            const int y = std::clamp(dualState.ptr_y * dualH / 65536, 0, dualH - 1);
            if (on || dualTouchWas) shell.touch(x, y, on);
            dualTouchWas = on;
            if (dualState.ptr_wheel && dualState.ptr_inside) shell.wheel(dualState.ptr_wheel);
        } else {
            dualTouchWas = on;
            if (on && !tapper.busy()) {
                out.touch = true;
                out.touchX = std::clamp(dualState.ptr_x * 320 / 65536, 0, 319);
                out.touchY = std::clamp(dualState.ptr_y * 240 / 65536, 0, 239);
            }
        }
    }
    return out;
}

void n3ds_overlay_frame()
{
    now = now_ms();
    pd_look_backdrop_use(env, &shell.settings); // MY LOOK's COMPANION BACKGROUND, while one is picked
    if (shell.settings.showPerf) perf_tick();
    if (known) {
        if (now - lastTick >= 100) {
            lastTick = now;
            reader->tick(now, now - lastX);
            on_scene();
            refresh_battle();
            update_pace();
        }
        if (now - lastSample >= 1000 || (!snapshot.valid && now - lastSample >= 300)) {
            lastSample = now;
            refresh();
            auto_refill();
            if (shell.nuzOn) shell.nuz_tick(snapshot, shell.battle);
            if (shell.hunt_going()) {
                const pd_hunt_found f = shell.hunt_tick(snapshot, shell.battle, wall_ms());
                if (f.any) {
                    char text[160];
                    const char* name = external->species(f.species);
                    if (f.repeat) std::snprintf(text, sizeof text, "Same %s as last time: wait a moment longer before you go", name);
                    else if (f.phase) std::snprintf(text, sizeof text, "SHINY %s! A phase after %d: the hunt goes on", name, f.count);
                    else std::snprintf(text, sizeof text, "SHINY %s! Found after %d", name, f.count);
                    if (!f.repeat) { bool off = false; shell_ff(off, true); shell.ff = false; }
                    say(text);
                }
            }
        }
    }
    placed = places();
    // What's drawn, at most once a refresh (fast-forward runs many of the game's frames in one).
    if (now - lastDraw < 14) return;
    lastDraw = now;
    draw_sheet();
    if (hostHud) {
        pd_hud msg {};
        if (sheetOn) {
            msg.pixels = sheetOut.data();
            msg.src_w = sheetW;
            msg.src_h = sheetH;
            msg.w = sheetW * sheetK;
            msg.h = sheetH * sheetK;
            msg.pct = 100;
            msg.active = 1;
        }
        env(PD_ENV_SET_HUD, &msg);
    }
    pd_web_companion web {};
    if (env(PD_ENV_WEB_COMPANION, &web) && web.enabled && !companionShown && !dual_companion_shown()) {
        draw_companion(341, 256, false);
        static bool webDown;
        if (web.down || webDown) shell.touch(web.x * 341 / 65536, web.y * 256 / 65536, web.down != 0);
        webDown = web.down != 0;
        pd_companion_panel panel {compPixels.data(), 341, 256};
        env(PD_ENV_SET_COMPANION_PANEL, &panel);
    }
    if (hostCompanion) {
        pd_companion msg {};
        if (compWindow() && compW > 0) {
            const bool lentWas = lookLent;
            const int fine = pd_look_lend_fine(pd_look_lend_ask(env, compW, compH, &lookLent), &shell.settings);
            if (lookLent != lentWas) shell.build_order(); // VIEW and the smooth FONT TYPEs come with the host's drawing
            draw_companion(compW, compH, true, fine);
            msg.pixels = compPixels.data();
            msg.src_w = compW * fine;
            msg.src_h = compH * fine;
            msg.active = 1;
        }
        env(PD_ENV_SET_COMPANION, &msg);
        compReply = msg;
    }
    if (dualOn) {
        pd_second_screen sec {};
        sec.active = 1;
        sec.show_comp_btn = 1;
        if (dual_companion_shown()) {
            if (dualFrameSent) {
                pd_second_frame off {};
                env(PD_ENV_SET_SECOND_FROM_FRAME, &off);
                dualFrameSent = false;
            }
            draw_companion(dualW, dualH, false);
            sec.pixels = compPixels.data();
            sec.w = dualW;
            sec.h = dualH;
            sec.mode = PD_SECOND_COMPANION;
            sec.companion_focused = companionShown;
        } else {
            // Azahar's side by side frame: the touch screen's 320 columns after the top screen's 400.
            pd_second_frame part {1, 400.0f / 720, 0, 320.0f / 720, 1};
            env(PD_ENV_SET_SECOND_FROM_FRAME, &part);
            dualFrameSent = true;
            sec.mode = PD_SECOND_DS_TOUCH;
        }
        env(PD_ENV_SET_SECOND_SCREEN, &sec);
    }
    pd_status_bar bar {};
    if (known) {
        bar.place = snapshot.valid ? external->place(snapshot.map) : nullptr;
        if (bar.place && (!*bar.place || *bar.place == '?')) bar.place = nullptr;
        bar.title = external->title();
        bar.money = snapshot.valid && snapshot.money >= 0 ? snapshot.money : -1;
    } else bar.money = -1;
    bar.enabled = shell.settings.statusBar;
    bar.active = !compWindow();
    env(PD_ENV_SET_STATUS_BAR, &bar);
    static std::string barsDir;
    barsDir = (shell.settingsDir.empty() ? std::string(".") : shell.settingsDir) + "/pokedaisy";
    pd_side_bars bars {std::clamp(shell.settings.sideBars, 0, 2), barsDir.c_str()};
    static int barsSent = -1;
    if (barsSent != bars.mode) { barsSent = bars.mode; env(PD_ENV_SET_SIDE_BARS, &bars); }
    pd_front_rows rows {};
    rows.press = shell.take_front_press();
    if (env(PD_ENV_FRONT_ROWS, &rows)) {
        shell.set_front_rows(rows.count, rows.label, rows.value, rows.group);
        if (rows.open_settings) { show_companion(); shell.open_front_rows(); }
    }
}

void n3ds_overlay_view(float& widen, float& zoom)
{
    widen = placed.widen;
    zoom = known && reader->scene == N3dsScene::Battle ? float(shell.battle_zoom_percent()) / 100 : 1;
}

bool n3ds_overlay_screens(pd_screens& out)
{
    out = pd_screens {};
    if (!hostScreens || windowW <= 0 || windowH <= 0) return false;
    out.w = canvas_w();
    out.h = canvas_h();
    auto add = [&](const DsRect& r, bool touch, int dim, int frame) {
        if (r.w <= 0 || r.h <= 0) return;
        auto& a = out.at[out.count++];
        // Azahar's side by side frame: the top screen's 400 columns, then the touch screen's 320.
        a.sx = touch ? 400.0f / 720 : 0;
        a.sw = touch ? 320.0f / 720 : 400.0f / 720;
        a.sh = 1;
        a.x = r.x; a.y = r.y; a.w = r.w; a.h = r.h;
        a.dim = dim;
        a.frame = frame;
    };
    const bool inset = placed.touch.w > 0 && placed.top.w > 0 && placed.touch.w < placed.top.w;
    if (shell.settings.swapScreens && !inset) { add(placed.touch, true, 0, 0); add(placed.top, false, 0, 0); }
    else { add(placed.top, false, 0, 0); add(placed.touch, true, placed.floats ? 110 : 0, placed.floats); }
    out.backdrop = shell.settings.sideBars == 0;
    out.dim = compWindow() ? 140 : quickShown ? 70 : 0;
    return true;
}

bool n3ds_overlay_ff_silent() { return ffOn && !shell.settings.ffAudio; }
void n3ds_overlay_before_state() { if (known) reader->camera_restore(); }
bool n3ds_overlay_load_held() { return known && shell.hunt_going() && pd_hunt_load_held(wall_ms()); }
void n3ds_overlay_loaded()
{
    if (!known) return;
    reader->reset();
    tapper.stop();
    floatingByHand = floatingAuto = false;
    bossArmed = bossLost = bossWasBattle = shinyCounted = false;
    bossState.clear();
    refillKind = refillPrev = 0;
    shell.battle = pd_snapshot {};
    shell.update_battle();
    shell.hunt_state_loaded();
    lastTick = lastSample = 0;
}
