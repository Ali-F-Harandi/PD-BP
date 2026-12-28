// The PS Vita's copy of 3ds/host/pd_session.h, built in place of the original (vita/core/pd_one_screen.h says why). Keep it in step
// with the original by hand: `diff 3ds/host/pd_session.h vita/host/pd_session.h` shows the Vita's changes.
// A running game, the same on every host that has the companion on a screen of its own: the 3DS (ctr/main.c) and the
// headless simulator (desktop/sim/). The host owns the screens, the sound and the files; this owns the core's frames,
// what the companion reads, what its taps do to the game, the QUICK MENU, the HUD and EXPAND.
#ifndef PD_SESSION_H
#define PD_SESSION_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "../../3ds/host/pd_draw_pace.h"
#include "../../linux/fly.h"
#include "../../linux/flight.h"
#include "../../3ds/host/pd_rom_options.h"
#include "../../3ds/core/pd_nuzlocke.h"
#include "../../3ds/core/pd_wide_look.h"
#include "../../linux/hud.h"
#include "../../3ds/host/pd_top_wings.h"
#include "../../linux/quick_menu.h"
#include "../../linux/game_save.h"
#include "../../3ds/core/pd_binput.h"
#include "../../3ds/core/pd_boxes.h"
#include "../../3ds/core/pd_game.h"
#include "../../3ds/core/pd_snapshot.h"
#include "../../3ds/core/pd_ui.h"
#include "../../3ds/host/pd_helpers.h"
#include "../../3ds/host/pd_items.h"
#include "../../3ds/host/pd_refresh.h"

struct mCore;

// Cosmetic companion data: at most about 3 Hz in wall time, also at fast-forward.
#define PD_SNAPSHOT_INTERVAL_MS 334
// Gameplay tracking retains its existing cadence while Nuzlocke is enabled.
#define PD_SNAPSHOT_EVERY 10
// The top screen, where the overlay (QUICK MENU, HUD, notices) and EXPAND's window go.
#define PD_TOP_W 400
#define PD_TOP_H 240
// STATUS BAR along the top screen's top edge: the game is drawn in the rows under it.
#define PD_STATUS_H 20
#define PD_GAME_STRIDE 240 // a GBA frame's own width, so EXPAND reads it without a copy

// A player's buttons this loop: the GBA's (PD_KEY_*) and what the host maps to the app's own.
struct pd_input {
    uint32_t held, down;
    bool quickMenu;  // QUICK MENU: pressed this loop
    bool ffHeld;     // FF HOLD
    int stickAngle;  // the left stick aims the ring: degrees clockwise from up, -1 = centred
    // LOOK AROUND: a right stick to move EXPAND's view with (a New 3DS's C-stick), -1..1 a side (right / down positive).
    bool lookStick;
    float lookX, lookY;
    // Frames run undrawn before this loop's own, at 1x only: an Old 3DS that fell a refresh or two behind catches up, so
    // the game and its sound keep their speed while the picture skips (gpSP 3D's frame skip). 0 = none.
    int catchUp;
    // How this loop's frame is drawn (pd_draw_pace.h's plan, gpSP on an Old 3DS); applied at 1x only.
    enum pd_draw_plan drawPlan;
};

// What the host does for the session.
struct pd_session_host {
    // STATES' slots: the file's path for mGBA's VFile and for stdio (they differ on the 3DS).
    void (*statePath)(void* ctx, int slot, char* vfPath, size_t vfLen, char* stdPath, size_t stdLen);
    // The save was about to change under a load: copied aside first.
    void (*backupSave)(void* ctx);
    void (*settingsChanged)(void* ctx);
    // The game's .cheats file (mGBA's format), by the ROM's CRC32; NULL = none here.
    void (*cheatPath)(void* ctx, uint32_t crc, char* path, size_t len);
    void* ctx;
    // EXPAND's drawing on a thread of its own: pd_session_wide_finish starts there, and join waits for it. NULL: drawn in place.
    void (*wideGo)(void);
    void (*wideJoin)(void);
    // The dev build's clock, for where a frame goes (pd_session_prof); NULL: not counted.
    uint64_t (*clock)(void);
    // FLIGHT AREA's file for one save of a ROM (by its CRC32 and flight_save_key); NULL = kept for this run only.
    void (*flightAreaPath)(void* ctx, uint32_t crc, uint32_t key, char* path, size_t len);
    // NUZLOCKE's file for a ROM (by its CRC32: whether it's on and its run); NULL = kept for this run only.
    void (*nuzlockePath)(void* ctx, uint32_t crc, char* path, size_t len);
    // This game's own file called [name] ("spoilers", "hunts", "clock" ...), by its CRC32; NULL = those are kept for this run only.
    void (*gamePath)(void* ctx, uint32_t crc, const char* name, char* path, size_t len);
    // The settings' file: with gamePath, SETTINGS FOR's THIS GAME keeps a game's own values beside it ("settings").
    const char* settingsPath;
    // GAME KITS: the folder of the player's .pdkit files (pd_kit.h), NULL = none.
    const char* kitsDir;
    // Nonzero: background companion reads use this wall-time interval.
    // Old 3DS uses 334 ms; zero preserves the original frame-based cadence.
    unsigned companionIntervalMs;
    // A ROM read on demand (the 3DS's 64 MB mode): the bytes a first start's pass reads next, so the SD card works while
    // it does; no length = it's over. NULL: the ROM is all in memory.
    void (*romAhead)(const void* at, size_t len);
    // MAKEOVER's looks, kept under <lookDir>/look from the games played here (pd_makeover.h); NULL: none.
    const char* lookDir;
    // SAVE GAME: the save's file copied aside before the game writes over it, false = it couldn't be (nothing is saved). NULL: none here,
    // so no SAVE GAME.
    bool (*backupForSave)(void* ctx);
};

// Clock ticks spent since the host last zeroed it: in the core, waiting for its renderer, in EXPAND, reading the snapshot,
// FREE FLIGHT's step and its drawing.
struct pd_session_prof {
    uint64_t run, wait, wide, snap, flightTick, flightDraw;
    // pd_session_start's steps (with a host clock): their names and ticks, for the host's log.
    const char* startName[20];
    uint64_t startTicks[20];
    int startSteps;
};

enum pd_job { PD_JOB_NONE, PD_JOB_GB_TAKEN, PD_JOB_PC, PD_JOB_SAVE, PD_JOB_HEAL, PD_JOB_REPEL, PD_JOB_BIKE, PD_JOB_BIKE_WAIT, PD_JOB_BIKE_RESTORE };

// The window's rectangle the frame fills (w 0: none): the game's pixels from (gameX, gameY) go in at (x, y).
struct pd_wide_hole {
    int x, y, w, h, gameX, gameY;
};

struct pd_session {
    struct mCore* core;
    struct pd_game game;
    struct pd_ui ui;
    struct pd_binput input;
    struct pd_snapshot snap, shown;
    struct pd_host_info host;
    struct pd_settings* settings;
    struct pd_session_host files;
    struct pd_session_prof prof;

    uint8_t* ewram;
    size_t ewramSize;
    uint8_t* iwram;
    size_t iwramSize;
    const uint8_t* rom;
    size_t romSize;

    const uint32_t* video; // the core's frame, PD_GAME_STRIDE wide
    unsigned frame;
    bool redraw;
    // Only a list moved under the stylus since the last draw (pd_ui.touchScrollOnly): pd_session_draw redraws its box alone
    // while [redraw] stays false.
    bool redrawScroll;
    bool redrawUrgent, snapshotRequested;
    uint64_t companionMs;
    struct pd_refresh_timer snapshotTimer;
    bool ffToggled, ff;
    bool leave;
    bool wasBusy;
    int speedDebt; // quarters of a frame owed at GAME SPEED
    unsigned catchUpFrames; // pd_input.catchUp's frames run so far (the dev build's stat)
    enum pd_draw_plan drawPlan; // the plan this loop's frame ran with: PD_DRAW_NOW where the speed or a scene ruled it out

    // The field read (pk_field_state) and EXPAND.
    uint32_t romCrc;
    bool fieldKnown, wideKnown;
    uint32_t wildSwitch;
    int fieldFlags;
    bool menuLatched;     // the last scene looked at was a menu screen (pd_session.c's menu_screen)
    bool wideReady;       // this frame shows EXPAND's window
    struct pd_wide_hole wideHole;
    struct pd_wide_look look; // LOOK AROUND's offset, and this loop's stick and walk
    float lookX, lookY;
    bool lookWalking;
    const uint32_t* nextVideo;
    int perfRight;        // FPS / CPU's right edge: the picture's, left of the HUD's minimap
    int topInset;         // the rows STATUS BAR takes at the top screen's top (0 = none): the game, FPS / CPU under it
    int speedQuarters;    // the speed this loop ran at, in quarters (4 = 1x), and whether it was FF: SPEED ON SCREEN
    int hintsHold;        // HINTS ON GAME: frames the tags outlast the move list reading busy (a cursor move's gap)
    bool speedFf;
    bool framePending;    // the core's run but the frame hasn't been waited for
    int wideW, wideH;     // ... this big, in game pixels
    int hudFieldFrames;
    int stripeIn; // the focus strip's slide, in frames
    struct hud_state hud;
    struct pd_top_wings wings; // HUD > LAYOUT's WINGS

    // The QUICK MENU.
    bool quickOpen;
    uint32_t quickHeld; // buttons pressed in the menu, kept from the game until let go (the app's menuHeld)
    int quickSel, quickCount;
    struct quick_item quick[QUICK_COUNT];
    char repelWhy[32];
    bool flyList, repelList;
    struct game_save gameSave; // SAVE GAME (linux/game_save.c), its question's list, and whether this start's backup was made
    bool saveList, saveBackedUp;
    int saveSel;
    int flySel, repelSel;
    int flyAsk, flyStage, flyWait, flyMapsec;
    bool flyFromMap; // the MAP's FLY asked: its list is the companion's
    uint32_t flyCallback;
    struct fly_targets flyTargets;
    const char* flyNames[FLY_MAX_TOWNS];
    int repelKinds[3], repelKindCount;
    char repelRows[3][48];
    const char* repelNames[3];
    const struct pd_config* flyCfg;
    const struct pd_config* flashCfg; // FLASH from the quick menu (linux/flash.c), where the ROM has its code
    int flashAsk;                     // 1+ = FLASH picked, run between two frames
    const struct pd_config* tmCfg;    // USE on a TM / HM (linux/tm_teach.c), where the ROM has its code
    int tmStage, tmWait, tmItem;      // 1 = the fade's on its way to the game's TM screen
    uint32_t tmCallback;
    bool itemsOk, pcOk, bikeOk, healOk;
    // HIDE BATTLE MENU: this game's battle menu can be left off the top screen (battle_menu_setup); the keys held last
    // frame, for the D-pad that steers the hidden menu's cursor.
    bool menuHideOk;
    uint32_t menuSteerWas;
    char gameSettings[512], gameSettingsKeys[1100]; // SETTINGS FOR: this game's file ("" = none) and the keys it holds
    unsigned turboFrames[2]; // TURBO A / B: frames A and B have been held
    struct pd_kit* kit; // the player's game kit this game is read with (pd_kit.h), NULL = none
    struct pd_helpers help; // GAMEPLAY's helpers, the shiny tools, UNDO TURN, SPOILERS, HUNT, MISSIONS (pd_helpers.h)

    // FREE FLIGHT, FLIGHT AREA and the scenic FLY (linux/flight.c over the app's pk_flight.c): NULL where the game can't.
    const struct pd_config* flightCfg;
    int flightAsk;           // 1+ = TAKE OFF / LAND picked, run between two frames
    int flightState;         // pk_flight_state() after the last frame
    int flightVehicle;       // FLY ON the words were last given with
    bool flightDrawn;        // the flight's shadow went into the last frame shown
    uint32_t flightKeysWas;  // flight_one_way: last frame's keys, and which way of two held flies
    bool flightVertical;
    bool uiWarm;             // pd_ui_warm done (the first draw)
    bool flightPending;      // ... and goes into this one once it's whole (frame_whole)

    // REUSABLE TMS / INSTANT TEXT: their writes for this ROM (pd_rom_options), and whether they're in.
    struct pd_rom_write tmWrites[PD_TM_SITES_MAX], textWrites[PD_TEXT_WRITES_MAX];
    int tmCount, textCount;
    bool tmApplied, textApplied;
    struct pd_rom_write wildGate; // WILD ENCOUNTERS OFF in a game with no switch of its own for it
    int wildGateCount;
    bool wildGateIn;

    // TRADE EVOS: the config's functions checked in this ROM; EVOLVE asked (run between frames).
    bool tradeEvoOk, evolveAsk;

    // NUZLOCKE: this game's tracker, whether it's on, where it's kept.
    struct pd_nuz_tracker nuz;
    bool nuzOn, nuzSupported;
    char nuzPath[300];
    bool scenic;             // the flight up there is the scenic FLY's (the trip runs faster)
    int scenicAsk;           // 1+ = FLY STYLE SCENIC to scenicMapsec, routed between two frames
    int scenicMapsec;
    bool flightAreaAnywhere; // pk_flight was told ANYWHERE
    int flightAreaTold;      // the frame FLIGHT AREA's edge was last explained
    struct flight_area flightArea;

    // USE / GIVE / TAKE, each run between frames.
    int itemAsk;   // 1 = pick wanted, 2 = apply, 3 = take
    struct pd_party_targets itemTargets;
    enum pd_job job;
    int jobItem, jobFrames, jobTries;
    bool bikeWasRiding, bikeTook;
    uint16_t bikeOld;
    uint32_t gameKeys;
    int gameKeyFrames;

    // The Game Boy games' PC / FLY / WILD ENCOUNTERS: NULL where the cart isn't known.
    const struct gb_field* gbField; // linux/gb_field.c's, for a Game Boy cart
    bool gbWildHeld;

    // CHEATS: the file's text.
    char* cheatText;
    size_t cheatLen;
    bool cheatsOn;

    // BOXES.
    struct pd_boxes boxes;
    int boxAsk; // the PC's move asked: enum pd_action
    bool swapAsk; // the summary's SWITCH asked: ui.switchFrom / switchTo

    // What the overlay shows.
    char notice[160];     // a sentence, in the longest language
    int noticeFrames;
    int lastAspect; // VIEW: a move to EXPAND 1x shows that it's experimental
    uint32_t overlayKey;
    bool overlayShown, overlayDirty, overlayDim;

    // STATES.
    int undoSaveSlot; // the slot a SAVE replaced, -1 = none
    uint32_t thumbs[PD_STATE_SLOTS][PD_STATE_THUMB_W * PD_STATE_THUMB_H];

    // One screen (the Vita; set before pd_session_start): the game alone on it and the companion opened over it, as the
    // app has it on a one-screen device. The HUD has its buttons (PC, BAG, WILD, COMPANION) and they and the QUICK MENU
    // are tapped (pd_session_touch); the QUICK MENU has COMPANION; no focus strip, and the buttons stay with the companion
    // off the field (the host decides when they come back).
    bool oneScreen;
    bool companionAsk;       // the companion was asked for (the QUICK MENU's COMPANION, a HUD part): the host opens it on ui.tab
    struct hud_hits hudHits; // where the HUD's parts were drawn last (top-screen pixels)
    bool tapDown;
    int tapX0, tapY0, tapX, tapY;
};

// The core has its ROM and save and has been reset, [video] is the buffer it draws in. Sets up what the companion
// reads, scans the ROM's art.
void pd_session_start(struct pd_session* s, struct mCore* core, const uint32_t* video, struct pd_settings* settings,
                      const struct pd_session_host* files);
// The settings written back: a game's own file first while it has one (SETTINGS FOR), else files.settingsPath.
void pd_session_settings_save(struct pd_session* s);
// The player leaves the game: what's kept of it is written, the memory it took given back.
void pd_session_end(struct pd_session* s);
// One loop: the QUICK MENU, the frames (several in fast-forward), the jobs between them, the overlay.
void pd_session_tick(struct pd_session* s, const struct pd_input* in, unsigned ms);
// One emulated frame with the player's keys held: the battle's touch controls may take the keys over.
void pd_session_run_frame(struct pd_session* s, uint32_t playerKeys, bool last);
// The next frame is drawn in this buffer (the host hands out two in turn); s->video stays the last whole frame until then.
void pd_session_set_video(struct pd_session* s, const uint32_t* video);
// What pd_ui_take_action handed over: true if the session has dealt with it (else it's the host's: CLOSE GAME ...).
bool pd_session_action(struct pd_session* s, enum pd_action action);
// X on the field: the game's buttons go to the companion (Android's bottom focus), a silver strip on the game's picture
// pointing down at it. Leaving the field brings them back by itself.
bool pd_session_can_focus(const struct pd_session* s);
// One screen: a finger on the game's screen, in top-screen pixels (PD_TOP_W x PD_TOP_H), down every frame it's held, then
// up. A tap picks a QUICK MENU tile or list row (outside them closes it) or presses the HUD part it started and ended on.
bool pd_session_touch(struct pd_session* s, int x, int y, bool down); // true: a tap that did something
void pd_session_set_focus(struct pd_session* s, bool on);
// Draws the companion on the bottom canvas.
void pd_session_draw(struct pd_session* s, struct pd_canvas* bottom);
// A Game Boy / Color game (160x144): its picture is pillarboxed in white, never stretched.
bool pd_session_game_boy(const struct pd_session* s);
// The last frame stays on screen (the battle's switch drives the game's party menu behind it).
bool pd_session_holds_frame(const struct pd_session* s);
// The overlay's canvas (PD_TOP_W x PD_TOP_H, alpha in the top byte); redrawn when overlayDirty.
const uint32_t* pd_session_overlay(struct pd_session* s);
// The size the game is drawn at now (enum pd_screen_mode): SCREEN's, but never PIXEL 1x in EXPAND, and 1.5x in a battle.
int pd_session_screen(const struct pd_session* s);
// WINGS shows: the game pixel for pixel, EXPAND and VIEW waiting.
bool pd_session_wings(const struct pd_session* s);
// FPS / CPU's picture, *w x PD_PERF_H pixels in a PD_PERF_W-wide buffer (alpha in the top byte, 0 = see-through).
#define PD_PERF_W 128
#define PD_PERF_H 16
const uint32_t* pd_session_perf(unsigned fpsTenths, unsigned cpuPercent, int* w);
// EXPAND's window, s->wideW x s->wideH pixels, when s->wideReady.
const uint32_t* pd_session_wide(const struct pd_session* s);
// EXPAND's deferred drawing (pk_wide_finish) and then FREE FLIGHT's clouds over its margins: the host's wideGo thread runs
// this (it's called in place without one).
void pd_session_wide_finish(void);
// STATES: the slot's file and picture; the save state of the session's game.
bool pd_session_save_state(struct pd_session* s, int slot);
bool pd_session_load_state(struct pd_session* s, int slot);
bool pd_session_undo_save(struct pd_session* s);
bool pd_session_undo_load(struct pd_session* s);
void pd_session_show(struct pd_session* s, const char* text);

bool pd_session_read(void* ctx, uint32_t addr, void* out, size_t len);
bool pd_session_write(void* ctx, uint32_t addr, const void* data, size_t len);

#endif
