// The companion's game helpers on a host of our own (pd_session.c: the 3DS, the Vita): GAMEPLAY's patches of the game's code
// (NO HMS NEEDED, EXP SHARE, LEVEL CAP, LOW HP BEEP, FIELD POISON, ALWAYS CATCH, EASY FISHING; a Game Boy game's own set,
// pd_gb_patches.h, with INSTANT TEXT, REUSABLE TMS and RUNNING SHOES), SHINY ODDS, WILD PIN, AUTO
// REFILL, SHINY ALERT, QUICK HATCH, POKéMON CENTER, LAST BALL, GAME CLOCK, UNDO TURN and BOSS RETRY, and what the companion keeps per game
// (SPOILERS, SHINY HUNT, MISSIONS). The desktop core has the same in libretro/pd_libretro.c: keep the rules in step.
//
// It knows the session only through pd_helper_io, so the Vita's own pd_session.c runs it too.
#ifndef PD_HELPERS_H
#define PD_HELPERS_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "../core/pd_binput.h"
#include "../core/pd_boxes.h"
#include "../core/pd_game.h"
#include "../core/pd_gb_patches.h"
#include "../core/pd_hunt.h"
#include "../core/pd_missions.h"
#include "../core/pd_qol.h"
#include "../core/pd_shiny_odds.h"
#include "../core/pd_snapshot.h"
#include "../core/pd_spoilers.h"
#include "../core/pd_uncaught.h"
#include "../core/pd_ui.h"
#include "pd_center.h"
#include "pd_makeover.h"
#include "pd_rom_options.h"

struct mCore;
struct hud_state; // linux/hud.h

// What the session does for them. All but path and the states are always there.
struct pd_helper_io {
    void* ctx;
    pd_read_fn read;
    pd_write_fn write;
    // The game's code in the cartridge, recompiled code thrown out where it's needed.
    bool (*romWrite)(void* ctx, uint32_t addr, const uint8_t* data, int len);
    void (*show)(void* ctx, const char* text, int frames); // a notice on the game's screen
    void (*ffOff)(void* ctx);                              // a shiny: fast-forward stops
    void (*clock)(void* ctx, int64_t offset);              // the game's clock, [offset] seconds from the device's
    // This game's own file called [name] ("spoilers", "hunts" ...); false = nothing is kept past this run.
    bool (*path)(void* ctx, const char* name, char* path, size_t len);
    // A state beside the game's own called [name]; the load can be taken back (UNDO LOAD). Never the save data.
    bool (*saveState)(void* ctx, const char* name);
    bool (*loadState)(void* ctx, const char* name);
    // A Game Boy cart's patches (pk_cheats_patch at PD_GB_TAG + its offsets), and all of them taken out at once.
    bool (*gbPatch)(void* ctx, const struct pd_gb_write* w);
    void (*gbUnpatch)(void* ctx);
    // MAKEOVER (pd_makeover.h): the palettes already loaded swapped, and the folder the looks are kept in (NULL: none).
    void (*repalette)(void* ctx, const uint8_t* from, int n, const uint8_t* to);
    const char* lookDir;
};

// How the game stands this frame.
struct pd_helper_now {
    unsigned frame;
    int fieldFlags;  // pk_field_state's
    int scene;       // pk_wide_scene, -1 = not known here
    bool menuOpen;   // the QUICK MENU is over the game
    bool flying;     // FREE FLIGHT, FLY's fade: the field isn't the player's
};

#define PD_UNDO_RING 3

struct pd_helpers {
    struct mCore* core;
    struct pd_game* game;
    struct pd_ui* ui;
    struct pd_binput* input;
    struct pd_host_info* host;
    struct pd_settings* settings;
    const struct pd_snapshot* snap;
    const struct pd_boxes* boxes; // read while BOXES is open, NULL = this game's aren't known
    struct pd_helper_io io;
    const uint8_t* rom;
    size_t romSize;
    bool gba, on; // on: a GBA game the companion reads, not a blocked one
    // A Game Boy game's patches: found once (gbHave: which of them it has), in or out by a bit each.
    struct pd_gb_patches* gb;
    unsigned gbHave, gbIn;
    bool gbGame; // a Game Boy game the companion reads, not a blocked one: its alerts and BOSS RETRY
    // CHEATS' BUILT IN (PD_CHEAT_* bits): this game's, and each battler's PP as it came out (by species + moves).
    uint8_t builtIn;
    uint8_t builtInWho[2][PD_BATTLER_WHO], builtInPp[2][4];
    bool builtInKept[2];
    unsigned builtInFrames; // of this battle (PD_PARTY_REFILL_EVERY)
    struct pd_makeover makeover;

    // The patches: their writes, and whether they're in.
    struct pd_rom_write beep[PD_QUIET_WRITES_MAX], poison[PD_QUIET_WRITES_MAX], ball[1], fish[PD_FISHING_WRITES],
        hm[PD_HM_WRITES_MAX];
    int beepCount, poisonCount, ballCount, fishCount, hmCount;
    bool beepIn, poisonIn, ballIn, fishIn, hmIn, expIn;
    struct pd_qol_exp exp;
    bool expOk, expByGame, capOk;
    struct pd_qol_level_cap cap;
    int capNow;

    bool itemsOk;
    int refillKind, refillSteps;

    struct pd_shiny_target shinyTarget;
    struct pd_shiny_roller* shinyRoller; // 32 KB: only while SHINY ODDS is on
    bool shinyOk;
    int shinyHunt;
    bool shinyCounted, shinyAlerted, shinyAlertWas;
    struct pd_uncaught uncaught;

#define PD_PIN_BYTES 48
    uint32_t pinAddr; // 0 = no pin in
    int pinLen, pinGroup, pinNum;
    uint8_t pinOrig[PD_PIN_BYTES], pinData[PD_PIN_BYTES];
    bool pinWasBattle;

    struct pd_hatch hatch;
    bool hatchAsk;

    // POKéMON CENTER: the game's specials, the service asked (a PD_ACTION_CENTER_*), RELEARN's fade (stage 1).
    struct pd_center center;
    bool centerOk;
    int centerAsk, centerTries, centerStage, centerWait, centerSlot, centerMove;
    uint32_t centerPersonality, centerCallback;

    struct pd_qol_ball ballFns;
    bool throwOk;
    int ballLast, throwItem, throwFrames;
    struct pd_item ballPrev[PD_POCKET_SLOTS];
    int ballPrevCount, ballBoxRoom;

    int clockSaved;

    bool missionsOk;
    struct pd_mission_log* missions;

    // UNDO TURN's states, in files turn0 .. 2; BOSS RETRY's, in one.
    int undoHead, undoDepth, undoLast, undoCursor, undoBusy;
    bool undoAtNewest, undoPending, undoLoading, undoOwnLoad, undoRefusedRun, undoAsk;
    bool bossTried, bossArmed, bossLost, bossAsking, bossPending, bossOwnLoad, retryAsk;

    unsigned spoilAt, huntAt, capAt, writeAt; // the frame each was last looked at
    bool redraw;                              // the companion shows something new: the session takes it
};

// The game has started: which helpers it has (pd_helper_scan.h's places, the config), their files read, and the settings'
// patches put in. [h] keeps the pointers it's given; everything it held of the last game is let go first.
void pd_helpers_start(struct pd_helpers* h, struct mCore* core, struct pd_game* g, struct pd_ui* ui, struct pd_binput* in,
                      struct pd_host_info* host, struct pd_settings* settings, const struct pd_snapshot* snap,
                      const struct pd_boxes* boxes, bool itemsOk, bool healOk, const struct pd_helper_io* io);
void pd_helpers_end(struct pd_helpers* h); // its files written, its memory given back
// A setting changed: the patches in or out, GAME CLOCK moved.
void pd_helpers_settings(struct pd_helpers* h);
// After every emulated frame: what the game has to meet before its next one.
void pd_helpers_frame(struct pd_helpers* h, const struct pd_helper_now* now);
// After a sample was read into [snap].
void pd_helpers_sample(struct pd_helpers* h, const struct pd_helper_now* now);
// Between two frames, once a loop: the game's own code can be called and states can be made here.
void pd_helpers_jobs(struct pd_helpers* h, const struct pd_helper_now* now);
// True if [action] was one of theirs.
bool pd_helpers_action(struct pd_helpers* h, enum pd_action action);
// A state was loaded, or the game restarted: what they knew of the game is stale.
void pd_helpers_jumped(struct pd_helpers* h);
// Whether a LOAD STATE or RESTART should wait: a shiny is out.
bool pd_helpers_load_held(const struct pd_helpers* h);
// The HUD's hunt.
void pd_helpers_hud(const struct pd_helpers* h, struct hud_state* hud);

#endif
