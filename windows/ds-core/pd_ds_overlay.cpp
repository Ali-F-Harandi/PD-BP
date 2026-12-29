// The Windows DS core's overlay: the app's companion and quick menu over the running game. It draws through the same
// portable presentation the Linux DS core (linux/libretro-ds/) and the 3DS port use, so the two screens show what the
// app shows: the companion's tabs, its settings, the map in the player's own cartridge art. The DS reader itself
// (linux/dsperate/companion.cpp) is the Kotlin Gen4 / Gen5 readers' port and needs nothing from the engine but main RAM.
//
// The quick menu's PC, FLY and REPEL are the game's own: a job runs one of its functions from its main loop
// (app/src/main/cpp/nds/pk_nds_call.cpp, the same recipes the app uses), so the storage menu it opens, the flight it
// flies and the steps it arms are the game's, not ours.
#include "pd_ds_overlay.h"
#include <random>

#include "libretro.h"
#include "bag_view.h"
#include "companion.h"
#include "companion_ui.h"
#include "data_gen.h"
#include "guide_view.h"
#include "layout.h"
#include "map_art.h"
#include "map_view.h"
#include "party_view.h"
#include "pd_canvas.h"
#include "pd_style.h"
#include "pd_game.h"
#include "pd_shiny_odds.h"
#include "pd_ui.h"
#include "pd_look_lend.h"
#include "pk_nds.h"
#include "pk_nds_call.h"
#include "pk_nds_call_abi.h"
#include "pk_nds_call_memory.h"
#include "pk_nds_itcm_image.h"
#include "pk_nds_cores.h"
#include "battle_strip.h"
#include "battle_moves.h"
#include "boundless.h"
#include "cart_names.h"
#include "names_font.h"
#include "shiny_odds.h"
#include "pk_nds_field.h"
#include "sha1/sha1.hpp"
#include <algorithm>
#include <cstddef>
#include <cstring>
#ifndef _WIN32
#include <ctime>
#include <sys/resource.h>
#include <unistd.h>
#endif
extern "C" {
#include "hud.h"
#include "pd_icon.h"
#include "pd_tr.h"
#include "quick_menu.h"
}
#include "hud_window.h"

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>

// pd_ds_core.cpp: the host environment this core was given.
retro_environment_t pd_ds_environment(void);

namespace {

DsCompanionUi shell;
// The companion's FF row: the host owns fast-forward (its hotkey and the quick menu's tile), so the row asks it.
bool shell_ff(bool& on, bool write)
{
    if (write) return overlay_set_fast_forward(on);
    on = overlay_fast_forward();
    return true;
}
// FF / SPEED and SOUND (PD_ENV_SET_PLAYBACK / GET_PLAYBACK): the host owns the frame loop and its audio device.
bool shell_playback(DsPlaybackState& state, bool write)
{
    retro_environment_t env = pd_ds_environment();
    if (!env) return false;
    struct pd_playback p { state.volume, state.muted ? 1 : 0, state.ffSpeed, state.rewind ? 1 : 0, state.gameSpeed };
    if (write) return env(PD_ENV_SET_PLAYBACK, &p);
    if (!env(PD_ENV_GET_PLAYBACK, &p)) return false;
    state.volume = p.volume < 0 ? 0 : p.volume > 100 ? 100 : p.volume;
    state.ffSpeed = p.ffSpeed;
    state.muted = p.muted != 0;
    state.rewind = p.rewind != 0;
    state.gameSpeed = p.gameSpeed < 0 ? 0 : p.gameSpeed > PD_GAME_SPEED_COUNT - 1 ? PD_GAME_SPEED_COUNT - 1 : p.gameSpeed;
    return true;
}
// The companion's ACHIEVEMENT POPUPS / PROGRESS POPUPS rows: the host's RetroAchievements switches, the same two its
// RETRO page keeps in ra.ini.
bool shell_ra_popups(DsRaPopups& state, bool write)
{
    retro_environment_t env = pd_ds_environment();
    if (!env) return false;
    struct pd_ra_popups p { state.popups ? 1 : 0, state.progress ? 1 : 0 };
    if (write) return env(PD_ENV_SET_RA_POPUPS, &p);
    if (!env(PD_ENV_GET_RA_POPUPS, &p)) return false;
    state.popups = p.popups != 0;
    state.progress = p.progress != 0;
    return true;
}
// The companion's RESUME GAMES / TIPS rows: the host's own (host.ini).
bool shell_app_prefs(DsAppPrefs& state, bool write)
{
    retro_environment_t env = pd_ds_environment();
    if (!env) return false;
    struct pd_app_prefs p { state.resume ? 1 : 0, state.tips ? 1 : 0 };
    if (write) return env(PD_ENV_SET_APP_PREFS, &p);
    if (!env(PD_ENV_GET_APP_PREFS, &p)) return false;
    state.resume = p.resume != 0;
    state.tips = p.tips != 0;
    return true;
}
// DISCORD / SEND A BUG REPORT / HELP: the host opens the link in the player's browser.
bool shell_open_url(const std::string& url)
{
    retro_environment_t env = pd_ds_environment();
    return env && env(PD_ENV_OPEN_URL, const_cast<char*>(url.c_str()));
}
bool shell_links()
{
    retro_environment_t env = pd_ds_environment();
    return env && env(PD_ENV_OPEN_URL, nullptr);
}
// CLICK SOUND / LOW HP BEEP: the host mixes a short tone; 0 click, 1 beep.
bool shell_sound(int kind)
{
    retro_environment_t env = pd_ds_environment();
    return env && env(PD_ENV_PLAY_SOUND, kind < 0 ? nullptr : &kind);
}
DsCompanion snapshot;                      // what the save holds, read every twelve frames while it shows
// BOSS RETRY: a state kept from a trainer battle's start, loaded back when the party is wiped out.
std::vector<uint8_t> bossState;
bool bossArmed = false, bossLost = false, bossWasBattle = false;
DsMapArt map;                              // the game's map, from the cartridge
DsDexArt dexArt;                           // the dex pages, from the cartridge
std::vector<std::vector<uint32_t>> icons;  // party icons, from the cartridge
DsGame companionGame = DsGame::Unsupported;
const PkNdsFieldGame* fieldGame = nullptr; // where this game keeps its field, for the field's state and its functions
bool supported = false;                    // the exact ROM the DS companion's layout was checked on
bool soulSilver = false;
// SHINY ALERT: the wild battle on screen has been counted.
bool shinyWildCounted = false;
bool companionShown = false;               // the companion has the picture
// The companion as a window over the game (overlay_companion_window): its picture's size (0: it fills the frame) and the
// host's last answer, the mouse over it.
int compW = 0, compH = 0;
int compFine = 1;                          // pixels a unit of the window's picture (pd_look_lend_fine)
bool (*lookEnv)(unsigned, void*) = nullptr;
bool lookLent = false;
std::vector<uint32_t> compPixels, compInner;
pd_companion compReply {};
bool compTouchWas = false, compDimHeld = false;
bool webOn = false;                        // the host's web companion is on: its page needs a companion panel every frame
int fillFine = 1;                          // the companion filling the picture: pixels a unit (its frame that much larger)
bool quickShown = false;                   // the quick menu has it
int quickSelected = 0, quickW = 0, quickH = 0;
int holdFrames = 0;
int tick = 0;
const uint8_t* ram = nullptr;
size_t ramSize = 0;
std::vector<uint32_t> menu;                // the quick menu's own canvas (QUICK_CLEAR where nothing is drawn)

// The HUD over the field: the same pass the Linux DS core draws (hud_ds_draw, hud_ds_minimap), on the top screen's own
// 256x192, and the cursor the HUD shortcut puts on it. The scene policy is the Linux core's too: the field alone, lit,
// for a moment, owns the screen; a menu, a battle or a fade takes the HUD away.
DsScenePolicy scene;
std::vector<uint32_t> hudPixels;           // its canvas, QUICK_CLEAR where nothing is drawn
std::vector<std::vector<uint32_t>> hudItemIcons;
hud_hits hudHits {};
int hudFocus = -1;
int hudWild = -1;
int repelFull = 0;
int refillKind = 0, refillPrev = 0;      // AUTO REFILL's working kind and last count
int viewX = 0, viewY = 0;                  // the top screen's corner in the game picture
// The HUD's 256x192 picture's box in the picture: the 1x top screen's place and size on screen, so a ZOOM step's
// smaller scale leaves it where it was and SIZE's smaller HUD stays its corners (draw_hud blends it there).
int hudBoxX = 0, hudBoxY = 0, hudBoxW = PK_NDS_W, hudBoxH = PK_NDS_H;
// The width SIZE's quarters are measured from: the box at 4:3 (a 1x top screen), never wider. EXPAND's box is the whole
// window, wider than that: its quarters go to the window's corners at the top screen's size, not stretched across it.
int hud_quarter_base()
{
    const long fit = (long) hudBoxH * PK_NDS_W / PK_NDS_H;
    return (int) (fit < hudBoxW ? fit : hudBoxW);
}
std::vector<uint32_t> hudNative;           // the HUD at the window's pixels, for a host that draws it (overlay_hud_native)
bool hudNativeOn = false;                  // this frame's HUD is over the picture
bool hudHost = false;                      // the host draws it (PD_ENV_SET_HUD): draw_hud keeps it out of the frame
int hudNativePx = 0;                       // > 0: drawn for the window, hudCanvasW x hudCanvasH (ds_hud_window)
int hudCanvasW = PK_NDS_W, hudCanvasH = PK_NDS_H;
double hudClearBottom = 0.19;              // the share of the height its bottom right corner takes (overlay_hud_clear)
bool (*hudEnv)(unsigned, void*) = nullptr; // the core's environment, for the HUD's room in the window
int hudNativePct = 0;                      // SIZE's percentage: 100 the box, less its four corners, each a quarter scaled by it
bool viewShown = false;                    // the top screen is the one in the picture
bool pointerDown = false;                  // last frame's mouse / touch press, for a click on the HUD or the menu
int frameFieldBits = 0;                    // this frame's field read, for the core's battle-wide picture

// INSTANT TEXT and REUSABLE TMS (DsInstantText.kt / DsReusableTms.kt): the same scans and patches as the Linux DS
// core, through the app's melonDS engine (pk_nds_read / pk_nds_code_write, which tells the JIT).
constexpr uint32_t ARM9_BASE = 0x02000000, ARM9_SCAN = 0x100000, DS_TEXT_ROUTINE = 0x01FFF000;
constexpr int ANY = -1;
const uint8_t DS_TEXT_CODE[] = {
  0x70,0xb5,0x04,0x1c,0x00,0x25,0x20,0x1c,0xff,0xf7,0xfa,0xff,0x00,0x28,0x07,0xd1,0x01,0x35,0xff,0x2d,0x0d,0xd2,
  0x00,0x26,0x21,0x1c,0x2a,0x31,0x0e,0x70,0xf2,0xe7,0x00,0x2d,0x07,0xd0,0x01,0x28,0x04,0xd1,0x60,0x68,0xff,0xf7,
  0xe9,0xff,0x01,0x20,0x00,0xe0,0x00,0x20,0x70,0xbd,
};
struct DsTextPatch { bool found = false; uint32_t site = 0; uint8_t original[4] {}, patched[4] {}, routine[sizeof DS_TEXT_CODE] {}; };
struct DsTmsPatch { bool found = false; uint32_t site = 0; uint8_t original[2] {}, patched[2] {}; };
DsTextPatch dsText;
DsTmsPatch dsTms;
unsigned dsPatchFrame = 0, dsTextTries = 0, dsTmsTries = 0;

bool ds_bl(const std::vector<uint8_t>& b, size_t at)
{
    return at + 3 < b.size() && (b[at + 1] & 0xF8) == 0xF0 && (b[at + 3] & 0xF8) == 0xF8;
}
uint32_t ds_bl_target(const std::vector<uint8_t>& b, size_t at)
{
    const uint32_t h1 = b[at] | (b[at + 1] << 8), h2 = b[at + 2] | (b[at + 3] << 8);
    int off = int((h1 & 0x7FF) << 12) | int((h2 & 0x7FF) << 1);
    if (off & 0x400000) off -= 0x800000;
    return uint32_t(int32_t(ARM9_BASE + at + 4) + off);
}
void ds_bl_bytes(uint32_t at, uint32_t target, uint8_t out[4])
{
    const int32_t off = int32_t(target) - int32_t(at + 4);
    const uint16_t h1 = uint16_t(0xF000 | ((off >> 12) & 0x7FF)), h2 = uint16_t(0xF800 | ((off >> 1) & 0x7FF));
    out[0] = uint8_t(h1); out[1] = uint8_t(h1 >> 8); out[2] = uint8_t(h2); out[3] = uint8_t(h2 >> 8);
}
void ds_read_bytes(uint32_t at, uint8_t* out, size_t n)
{
    pk_ndsm_read(at, out, int(n));
}
void ds_write_bytes(uint32_t at, const uint8_t* in, size_t n)
{
    pk_ndsm_code_write(at, in, int(n));
}
bool ds_find_text()
{
    static const int SIG[] = {0x20,0x1C,ANY,ANY,ANY,ANY,0x00,0x28,0x04,0xD0,0x01,0x28,0x0E,0xD0,0x03,0x28,0x03,0xD0,0x10,0xBD,0x60,0x68};
    constexpr size_t SIG_SIZE = sizeof SIG / sizeof SIG[0];
    std::vector<uint8_t> ram(ARM9_SCAN);
    ds_read_bytes(ARM9_BASE, ram.data(), ram.size());
    std::vector<size_t> hits;
    for (size_t i = 0; i + SIG_SIZE <= ram.size() && hits.size() < 2; i += 2) {
        bool match = true;
        for (size_t k = 0; k < SIG_SIZE; ++k) if (SIG[k] != ANY && ram[i + k] != SIG[k]) { match = false; break; }
        if (match && ds_bl(ram, i + 2) && ds_bl(ram, i + 22)) hits.push_back(i);
    }
    if (hits.size() != 1) return false;
    const size_t at = hits[0];
    const uint32_t site = ARM9_BASE + uint32_t(at + 2);
    const uint32_t render = ds_bl_target(ram, at + 2), copy = ds_bl_target(ram, at + 22);
    if (render < ARM9_BASE || render >= ARM9_BASE + ARM9_SCAN || copy < ARM9_BASE || copy >= ARM9_BASE + ARM9_SCAN) return false;
    dsText.found = true;
    dsText.site = site;
    std::memcpy(dsText.original, ram.data() + at + 2, 4);
    std::memcpy(dsText.routine, DS_TEXT_CODE, sizeof DS_TEXT_CODE);
    ds_bl_bytes(DS_TEXT_ROUTINE + 8, render, dsText.routine + 8);
    ds_bl_bytes(DS_TEXT_ROUTINE + 42, copy, dsText.routine + 42);
    ds_bl_bytes(site, DS_TEXT_ROUTINE, dsText.patched);
    return true;
}
bool ds_find_tms()
{
    static const int SIG[] = {0x00,0x28,ANY,0xD1,ANY,0x48,0x01,0x22,ANY,0x58,0x0C,0x23,ANY,0x68,ANY,ANY};
    constexpr size_t SIG_SIZE = sizeof SIG / sizeof SIG[0];
    std::vector<uint8_t> ram(ARM9_SCAN);
    ds_read_bytes(ARM9_BASE, ram.data(), ram.size());
    std::vector<size_t> hits;
    for (size_t i = 4; i + SIG_SIZE + 4 <= ram.size() && hits.size() < 2; i += 2) {
        bool match = true;
        for (size_t k = 0; k < SIG_SIZE; ++k) if (SIG[k] != ANY && ram[i + k] != SIG[k]) { match = false; break; }
        if (match && (ram[i + 15] & 0xF8) == 0x88 && ds_bl(ram, i - 4) && ds_bl(ram, i + SIG_SIZE)) hits.push_back(i);
    }
    if (hits.size() != 1) return false;
    const size_t at = hits[0];
    const int off = int8_t(ram[at + 2]);
    const uint16_t b = uint16_t(0xE000 | (off & 0x7FF));
    dsTms.found = true;
    dsTms.site = ARM9_BASE + uint32_t(at + 2);
    dsTms.original[0] = ram[at + 2]; dsTms.original[1] = ram[at + 3];
    dsTms.patched[0] = uint8_t(b); dsTms.patched[1] = uint8_t(b >> 8);
    return true;
}
void ds_patch_sync()
{
    if (dsTms.found) {
        uint8_t now[2] {};
        ds_read_bytes(dsTms.site, now, 2);
        if (shell.settings.reusableTms && !std::memcmp(now, dsTms.original, 2)) ds_write_bytes(dsTms.site, dsTms.patched, 2);
        else if (!shell.settings.reusableTms && !std::memcmp(now, dsTms.patched, 2)) ds_write_bytes(dsTms.site, dsTms.original, 2);
    }
    if (dsText.found) {
        uint8_t now[4] {};
        ds_read_bytes(dsText.site, now, 4);
        if (shell.settings.instantText && !std::memcmp(now, dsText.original, 4)) {
            ds_write_bytes(DS_TEXT_ROUTINE, dsText.routine, sizeof dsText.routine);
            ds_write_bytes(dsText.site, dsText.patched, 4);
        } else if (!shell.settings.instantText && !std::memcmp(now, dsText.patched, 4)) ds_write_bytes(dsText.site, dsText.original, 4);
    }
}
void ds_text_tick()
{
    if (companionGame == DsGame::Unsupported || !shell.gen4_patches()) return;
    if (++dsPatchFrame % 30) return;
    if (shell.settings.reusableTms && !dsTms.found && dsPatchFrame >= 300 && dsTmsTries < 20) { ++dsTmsTries; ds_find_tms(); }
    if (shell.settings.instantText && !dsText.found && dsPatchFrame >= 300 && dsTextTries < 20) { ++dsTextTries; ds_find_text(); }
    ds_patch_sync();
}
void reset_patches()
{
    dsText = {}; dsTms = {}; dsPatchFrame = dsTextTries = dsTmsTries = 0;
}

// The game's own jobs: the PC's storage menu, FLY's checks and its flight. One at a time, as the app runs them.
int pcJob = 0, flyJob = 0;
// TRADE EVOS: the engine's CHECK (each slot's target) or START job, and the party it last checked.
int evoJob = 0;
// CHEATS: the game's Action Replay DS codes (the enabled sets of <saves>/pokedaisy/cheats/<ROM CRC32>.cheats, the file
// the game list's CHEATS page writes), as whole lines of words for melonDS's engine, and whether they're in now.
std::vector<uint32_t> cheatWords;
std::vector<int32_t> cheatLengths;
bool cheatsIn = false;
// SHINY ODDS: the foes already looked at (personality + checksum per slot) and whether the host was last told it's raised.
uint64_t shinySeen[2] = {~0ull, ~0ull};
int shinyOddsSaid = -1;
// GAME CLOCK / SEASON last handed to the engine (time * 10 + season), -1 = not yet.
int clockApplied = -1;
// SCENE SPEEDS: the speed last handed to the host (a PD_GAME_SPEEDS index, -1 = GAME SPEED's), -2 = not yet.
int sceneSent = -2;
std::mt19937 shinyRandom {std::random_device {}()};
bool evoChecking = false;
uint64_t evoParty = 0;
int evoAge = 0;
bool flyChecking = false;
const char* flyWhy = nullptr;
bool flyPicker = false;
bool tapTaken = false; // a tap the quick menu or the HUD took, until it's let go
int flySelected = 0, flySlot = -1;
uint32_t flyPersonality = 0;
struct FlyDestination { int x, y, header; const char* name; };
std::vector<FlyDestination> flyDestinations;

// REPEL: the three kinds the app offers, its pick-list and the answer of a use.
constexpr int repelItems[] = {79, 76, 77};
int repelChoices[3], repelCount = 0, repelSelected = 0;
std::string repelLabels[3];
bool repelPicker = false;

// An action's answer, drawn over the quick menu for two seconds (a frontend message is only logged).
std::string notice;
int noticeFrames = 0;

constexpr unsigned kAll = 0xFFFFu;
inline bool hit(unsigned pressed, unsigned id) { return (pressed & (1u << id)) != 0; }

// SHINY HUNT: the active hunt's count on the HUD (FieldHud's HuntCount).
int64_t wall_ms() { return (int64_t) std::time(nullptr) * 1000; }
void hunt_hud(hud_state& state)
{
    const pd_hunt* h = !(shell.settings.hudHidden >> PD_HUD_HUNT & 1) && shell.hunt_going() ? pd_hunt_active() : nullptr;
    state.hunting = h != nullptr;
    state.huntCount = h ? h->count : 0;
    state.huntTarget = h ? h->target : 0;
    const int odds = h ? pd_hunt_odds_of(h) : 0;
    state.huntChance = h && odds > 0 ? (int) (pd_hunt_chance_by(h->count, odds) * 100) : -1;
}

void say(const char* text)
{
    notice = text;
    noticeFrames = 120;
}

bool field_free(int bits)
{
    return (bits & PK_NDS_FIELD_SCREEN) && !(bits & (PK_NDS_FIELD_LOCKED | PK_NDS_FIELD_BATTLE | PK_NDS_FIELD_MENU | PK_NDS_FIELD_TEXT));
}
bool field_free() { return field_free(pk_ndsm_field_bits()); }

// The BOXES tab's moves write the running game's save image in RAM, as the app's PC moves do: only on a free field (no
// battle, menu, text or script, where the game holds the party or the box itself), never Mail (a letter in the box
// is lost) and never the party's last Pokemon that can fight. Null = allowed, else the reason shown.
// A move waits for a frame that leaves the party whole (ds_party_settled): the very next one, nearly always.
void settle_party()
{
    for (int i = 0; i < 8 && !ds_party_settled(ram, ramSize, companionGame); ++i) {
        pk_ndsm_set_keys(0);
        pk_ndsm_run_frame();
    }
}

// What the companion reads now, for FLY: a frame can end with the game halfway through a party record, which reads as no
// party at all, so it looks again a frame later instead of refusing.
DsCompanion read_party()
{
    DsCompanion now = ds_read_companion(ram, ramSize, companionGame);
    for (int i = 0; i < 8 && !now.valid; ++i) {
        pk_ndsm_set_keys(0);
        pk_ndsm_run_frame();
        now = ds_read_companion(ram, ramSize, companionGame);
    }
    return now;
}

const char* box_move_refused(int action, int partySlot, int box, int slot)
{
    if (!field_free()) return "Move POKéMON on the field, out of battles and menus.";
    if (!snapshot.valid) return "That move didn't work.";
    const auto& party = snapshot.party;
    auto mail = [](const DsMon& m) { return m.heldItem >= 137 && m.heldItem <= 148; };
    auto fighter = [](const DsMon& m) { return !m.egg && m.hp > 0; };
    if (action == 0 || action == 2) {
        if (partySlot < 0 || partySlot >= (int) party.size()) return "That move didn't work.";
        if (mail(party[(size_t) partySlot])) return "Take the Mail off first.";
        bool other = false;
        for (int i = 0; i < (int) party.size(); ++i)
            if (i != partySlot && fighter(party[(size_t) i])) other = true;
        // A swap brings a box Pokemon in: it counts when it can fight.
        if (!other && action == 2 && box >= 0 && box < (int) snapshot.boxes.size() && slot >= 0 && slot < 30 &&
            snapshot.boxes[(size_t) box].has[(size_t) slot] && !snapshot.boxes[(size_t) box].mons[(size_t) slot].egg)
            other = true;
        if (!other) return "That's your last POKéMON that can fight.";
    }
    return nullptr;
}

// One colour over the whole screen (a blank top screen, both screens dark): the scene policy's cue for a fade or a menu.
bool one_colour(const uint32_t* pixels)
{
    if (!pixels) return true;
    const uint32_t first = pixels[0] & 0xFFFFFFu;
    for (int gy = 0; gy < 12; ++gy)
        for (int gx = 0; gx < 16; ++gx)
            if ((pixels[(gy * 16 + 8) * 256 + gx * 16 + 8] & 0xFFFFFFu) != first) return false;
    return true;
}

uint32_t read_word(uint32_t address)
{
    uint8_t bytes[4] = {};
    pk_ndsm_read(address, bytes, 4);
    return uint32_t(bytes[0]) | (uint32_t(bytes[1]) << 8) | (uint32_t(bytes[2]) << 16) | (uint32_t(bytes[3]) << 24);
}

void refresh()
{
    if (companionGame == DsGame::Unsupported || !ram || !ramSize) {
        snapshot = DsCompanion {};
        return;
    }
    DsCompanion next = ds_read_companion(ram, ramSize, companionGame);
    ds_read_boxes(ram, ramSize, companionGame, next, &shell.dexArt);
    // ITEM POPUPS: an item the bag gained since the last read gets a short notice.
    if (shell.settings.itemPopups && snapshot.valid && next.valid) {
        for (const auto& item : next.bag) {
            int old = 0;
            for (const auto& had : snapshot.bag) if (had.id == item.id) old = had.count;
            if (item.count > old) {
                char text[128];
                std::snprintf(text, sizeof text, "Got %s", ds_item(item.id, companionGame));
                say(text);
            }
        }
    }
    // A read can catch the party mid decryption: the last coherent one stays. The rows are reloaded,
    // but the guide's cursor, scroll and open row stay as the player left them (the companion resets the HERE page
    // itself when the map changes, so a reset here would only snap the page back every few frames).
    if (next.valid) {
        snapshot = std::move(next);
        shell.guideLoadedPage = -1;
    }
    ds_map_update(map, snapshot);
    if (fieldGame) ds_read_battle_companion(fieldGame, read_word, ram, ramSize, snapshot, shell.battle);
    ds_battle_party(snapshot, shell.battle);
    shell.update_battle();
    const bool inBattle = shell.battle.valid && shell.battle.inBattle;
    // BOSS RETRY: keep the state a trainer battle starts from, and load it back if the party is wiped out.
    if (inBattle && shell.settings.bossRetry) {
        if (shell.battle.isTrainer && !bossArmed) {
            const size_t n = pk_ndsm_state_mem(nullptr, 0);
            if (n) {
                bossState.resize(n);
                if (pk_ndsm_state_mem(bossState.data(), n) == n) bossArmed = true;
                else bossState.clear();
            }
        }
        bool all = !snapshot.party.empty();
        for (const auto& mon : snapshot.party) if (mon.hp > 0) all = false;
        if (bossArmed && all) bossLost = true;
    }
    if (bossWasBattle && !inBattle && bossArmed) {
        if (bossLost && !bossState.empty() &&
            pk_ndsm_load_state_mem_keeping_save(bossState.data(), bossState.size())) {
            bossState.clear(); bossArmed = bossLost = bossWasBattle = false;
            snapshot = DsCompanion {}; shell.battle = {}; shell.update_battle();
            return;
        }
        bossState.clear(); bossArmed = bossLost = false;
    }
    bossWasBattle = inBattle;
    // SHINY ALERT: one count per wild battle, from the foe's own record (the party the wild battle keeps it in).
    const bool wild = shell.battle.valid && shell.battle.inBattle && !shell.battle.isTrainer;
    if (!wild && !(frameFieldBits & PK_NDS_FIELD_BATTLE)) {
        shinyWildCounted = false;
    } else if (wild && !shinyWildCounted && shell.battle.battlers[PD_POS_OPPONENT_LEFT].species > 0 &&
               shell.battle.battlers[PD_POS_OPPONENT_LEFT].hasIvs) {
        shinyWildCounted = true;
        const auto& foe = shell.battle.battlers[PD_POS_OPPONENT_LEFT];
        const int battleNo = shell.shinyCount + 1; // this battle's place in the hunt, before the reset
        if (shell.shiny_wild(foe.shiny)) {
            bool off = false;
            if (shell.ffFn) shell.ffFn(off, true);
            shell.ff = false;
            char text[128];
            std::snprintf(text, sizeof text, "Shiny %s after %d wild battles! Fast-forward stopped.",
                          ds_species(foe.species, companionGame), battleNo);
            say(text);
        }
    }
    // PD_DS_OVERLAY: the snapshot as the companion sees it, when what it holds changes.
    static const bool log = std::getenv("PD_DS_OVERLAY") != nullptr;
    static int lastCount = -1;
    if (log && (int) snapshot.party.size() != lastCount) {
        lastCount = (int) snapshot.party.size();
        fprintf(stderr, "overlay: snapshot valid %d party %d icons %d map %dx%d trainer '%s'\n",
                (int) snapshot.valid, (int) snapshot.party.size(), (int) icons.size(), map.width, map.height,
                snapshot.trainer.c_str());
    }
    if (shell.mapX < 0) {
        shell.mapX = snapshot.mapX;
        shell.mapY = snapshot.mapY;
    }
}

void show_companion()
{
    quickShown = false;
    flyPicker = repelPicker = false;
    companionShown = true;
    holdFrames = 0;
    refresh();
    shell.mapX = snapshot.mapX;
    shell.mapY = snapshot.mapY;
    shell.frame.overlay = PD_OVERLAY_NONE;
    shell.frame.moreOpened = false;
    shell.picker = -1;
}

// A frame of the game, stretched to cover the overlay (the wide canvas already has the window's shape, so that is a
// straight copy two pixels over; a stacked canvas keeps the middle of its top screen instead of squashing).
void cover(const std::vector<uint32_t>& from, int fromW, int fromH, std::vector<uint32_t>& to, int w, int h)
{
    const double scale = std::max((double) w / fromW, (double) h / fromH);
    const double offX = (fromW - w / scale) / 2, offY = (fromH - h / scale) / 2;
    for (int y = 0; y < h; ++y) {
        const int sy = std::clamp((int) (offY + y / scale), 0, fromH - 1);
        for (int x = 0; x < w; ++x) {
            const int sx = std::clamp((int) (offX + x / scale), 0, fromW - 1);
            const uint32_t p = from[(size_t) sy * fromW + sx];
            // Dimmed over the menu, as the app dims the game behind the quick menu.
            to[(size_t) y * w + x] = 0xFF000000u | ((((p >> 16) & 0xFFu) * 150 / 255) << 16)
                                                  | ((((p >> 8) & 0xFFu) * 150 / 255) << 8)
                                                  | (((p & 0xFFu) * 150) / 255);
        }
    }
}

// The bag item of a Repel kind, its pocket, and how many there are: what REPEL offers.
const DsItem* bag_item(int id)
{
    const auto item = std::find_if(snapshot.bag.begin(), snapshot.bag.end(), [&](const DsItem& i) {
        return i.id == id && i.pocket == 0 && i.count > 0;
    });
    return item == snapshot.bag.end() ? nullptr : &*item;
}

uint32_t hm_owned_mask(const DsCompanion& current);

// NO HMS NEEDED stands in for Fly (HmFree.active in the app): on, and in Gen 5 with HM02 in the bag.
bool hm_fly(const DsCompanion& current)
{
    return shell.hasHmFree && shell.settings.noHms && (hm_owned_mask(current) & 2u) != 0;
}

bool has_flyer()
{
    const bool anyone = hm_fly(snapshot);
    return std::any_of(snapshot.party.begin(), snapshot.party.end(), [anyone](const DsMon& mon) {
        return !mon.egg && mon.species > 0 &&
               (anyone || std::find(mon.moves.begin(), mon.moves.end(), 19) != mon.moves.end());
    });
}

bool fly_supported()
{
    // Gen 4 flies to its spawn ids; Gen 5 to the towns the save has arrived in (the map points and their flags).
    return pk_nds_call_supported(fieldGame) &&
           ((fieldGame && fieldGame->gen == 5) || !ds_fly_spots(companionGame).empty());
}

// The cart as its header names it: code and revision.
bool rom_is(const char* code, int revision)
{
    char now[5] = {};
    return pk_ndsm_rom_code(now) && std::strncmp(now, code, 4) == 0 && pk_ndsm_rom_revision() == revision;
}

// NO HMS NEEDED: the carts its hooks were checked on (DsHmFree.CARTS in the app, keep in sync), on a dump the companion
// knows (a hack on a retail header gets them in the app only once its code is proven the cart's: DsRetailCode). Never
// Origin HeartGold (callSet 7: its own engine, on the Japanese HeartGold's header).
bool hm_free_supported()
{
    static const struct { const char* code; int revision; } carts[] = {
        {"CPUE", 1}, {"IPKE", 0}, {"IPGE", 0}, {"IRBO", 0}, {"IRAO", 0}, {"IREO", 0}, {"IRDO", 0},
        {"CPUE", 0}, {"CPUE", 10}, {"CPUF", 0}, {"CPUS", 0}, {"CPUI", 0},
        {"IPKE", 10}, {"IPKD", 0}, {"IPKF", 0}, {"IPKI", 0}, {"IPKS", 0}, {"IPKJ", 0}, {"IPKK", 0},
        {"IPGE", 10}, {"IPGD", 0}, {"IPGF", 0}, {"IPGI", 0}, {"IPGS", 0}, {"IPGJ", 0}, {"IPGK", 0},
    };
    if (!fieldGame || fieldGame->callSet == 7 || companionGame == DsGame::Unsupported) return false;
    for (const auto& c : carts) if (rom_is(c.code, c.revision)) return true;
    return false;
}

// LEVEL CAP: the US carts whose battle EXP checks the engine patches (LevelCap.find's DS line in the app, pk_nds_field's
// CAP_GAMES), with NEXT BOSS's teams for the level.
bool level_cap_supported()
{
    if (!fieldGame || companionGame == DsGame::Unsupported) return false;
    return rom_is("CPUE", 1) || rom_is("IPKE", 0) || rom_is("IPGE", 0) || rom_is("IRBO", 0) || rom_is("IRAO", 0) ||
           rom_is("IREO", 0) || rom_is("IRDO", 0);
}

uint32_t crc32_of(const uint8_t* data, size_t n)
{
    static uint32_t table[256];
    if (!table[1])
        for (uint32_t i = 0; i < 256; ++i) {
            uint32_t c = i;
            for (int k = 0; k < 8; ++k) c = (c & 1) ? 0xEDB88320u ^ (c >> 1) : c >> 1;
            table[i] = c;
        }
    uint32_t crc = 0xFFFFFFFFu;
    for (size_t i = 0; i < n; ++i) crc = table[(crc ^ data[i]) & 0xFF] ^ (crc >> 8);
    return crc ^ 0xFFFFFFFFu;
}

// CHEATS (DsCheats.words in the app, keep in sync): mGBA's .cheats as CheatFiles.parseMgba reads it - "# NAME" starts a
// set, "!disabled" before it turns it off - and each enabled set's hex words (spaces and '+' between them, a 12 / 16
// digit run cut after 8 digits), sent only as whole lines (an even count). Returns whether the file holds any code.
bool cheats_parse(const std::string& text)
{
    cheatWords.clear();
    cheatLengths.clear();
    bool any = false, open = false, enabled = true, nextDisabled = false;
    std::vector<uint32_t> words;
    auto close = [&]() {
        if (open && enabled && !words.empty() && words.size() % 2 == 0) {
            cheatWords.insert(cheatWords.end(), words.begin(), words.end());
            cheatLengths.push_back(int32_t(words.size()));
        }
        words.clear();
    };
    auto hex = [](const std::string& t, uint32_t& v) {
        if (t.empty() || t.size() > 8) return false;
        v = 0;
        for (const char ch : t) {
            const int d = ch >= '0' && ch <= '9' ? ch - '0' : ch >= 'a' && ch <= 'f' ? ch - 'a' + 10
                        : ch >= 'A' && ch <= 'F' ? ch - 'A' + 10 : -1;
            if (d < 0) return false;
            v = v << 4 | uint32_t(d);
        }
        return true;
    };
    size_t at = 0;
    while (at <= text.size()) {
        size_t end = text.find('\n', at);
        if (end == std::string::npos) end = text.size();
        std::string line = text.substr(at, end - at);
        at = end + 1;
        const size_t b = line.find_first_not_of(" \t\r"), e = line.find_last_not_of(" \t\r");
        line = b == std::string::npos ? std::string() : line.substr(b, e - b + 1);
        if (line.empty()) continue;
        if (line[0] == '#') {
            close();
            open = true;
            enabled = !nextDisabled;
            nextDisabled = false;
        } else if (line[0] == '!') {
            if (line.compare(1, std::string::npos, "disabled") == 0) nextDisabled = true;
        } else {
            if (!open) {
                open = true;
                enabled = !nextDisabled;
                nextDisabled = false;
            }
            for (char& ch : line) if (ch == '+' || ch == '\t') ch = ' ';
            size_t p = 0;
            while (p < line.size()) {
                const size_t q = line.find(' ', p);
                std::string token = line.substr(p, (q == std::string::npos ? line.size() : q) - p);
                p = q == std::string::npos ? line.size() : q + 1;
                if (token.empty()) continue;
                std::vector<std::string> parts {token};
                if (token.size() == 12 || token.size() == 16) parts = {token.substr(0, 8), token.substr(8)};
                for (const auto& part : parts) {
                    uint32_t v;
                    if (hex(part, v)) {
                        words.push_back(v);
                        any = true;
                    }
                }
            }
        }
    }
    close();
    return any;
}

void cheats_load(const char* saveDir, uint32_t romCrc)
{
    cheatWords.clear();
    cheatLengths.clear();
    cheatsIn = false;
    shell.hasCheats = false;
    if (!saveDir || !*saveDir) return;
    char path[4200];
    std::snprintf(path, sizeof path, "%s/pokedaisy/cheats/%08x.cheats", saveDir, (unsigned) romCrc);
    FILE* f = std::fopen(path, "rb");
    if (!f) return;
    std::string text;
    char buf[4096];
    size_t n;
    while ((n = std::fread(buf, 1, sizeof buf, f)) > 0 && text.size() < (1u << 20)) text.append(buf, n);
    std::fclose(f);
    shell.hasCheats = cheats_parse(text);
}

// CHEATS on: the codes into melonDS's Action Replay engine; off (or none): out again. RetroAchievements idle while any
// runs (the host hears PD_ENV_SET_CHEATS_ACTIVE, as from the GBA core).
void cheats_apply()
{
    const bool on = shell.hasCheats && shell.settings.cheats && !cheatLengths.empty();
    if (on) pk_ndsm_set_cheats(cheatWords.data(), int(cheatWords.size()), cheatLengths.data(), int(cheatLengths.size()));
    else pk_ndsm_set_cheats(nullptr, 0, nullptr, 0);
    cheatsIn = on;
    if (retro_environment_t env = pd_ds_environment()) {
        bool active = on;
        env(PD_ENV_SET_CHEATS_ACTIVE, &active);
    }
}

// SHINY ODDS (ShinyOdds.DsRoller in the app, keep in sync): a wild foe made shiny in the frames between the battle's setup
// being handed to it and the battle copying the parties, on the carts it was checked on (ShinyOdds.DS_VERIFIED).
bool shiny_odds_supported()
{
    if (!fieldGame || fieldGame->callSet == 7 || companionGame == DsGame::Unsupported) return false;
    return rom_is("CPUE", 1) || rom_is("IPKE", 0) || rom_is("IPGE", 0) || rom_is("IPKE", 10) || rom_is("IPGE", 10) ||
           rom_is("IRBO", 0) || rom_is("IRAO", 0) || rom_is("IREO", 0) || rom_is("IRDO", 0);
}

// GAME CLOCK (GameClock.offsetSeconds in the app, keep in sync): seconds to add to the device's clock so the game starts at
// [timeId]'s hour today (MORNING 7:00, DAY 13:00, NIGHT 23:00) and, with [seasonId], in the next month of that season
// (Gen 5's season = (month - 1) % 4, spring first; this month when it already is). 0 / 0 = the device's own time.
int64_t game_clock_offset(int timeId, int seasonId)
{
    if (!timeId && !seasonId) return 0;
    const time_t now = std::time(nullptr);
    std::tm local {};
    if (const std::tm* t = std::localtime(&now)) local = *t;
    else return 0;
    std::tm target = local;
    if (seasonId) {
        const int add = ((seasonId - 1) - local.tm_mon % 4 + 4) % 4;
        // The month moved as kotlinx's DatePeriod does: the day kept, or the month's last day when it has fewer.
        std::tm first = local;
        first.tm_mday = 1;
        first.tm_mon += add;
        first.tm_isdst = -1;
        std::mktime(&first);
        std::tm next = first;
        next.tm_mon += 1;
        next.tm_mday = 0;
        next.tm_isdst = -1;
        std::mktime(&next);
        target.tm_year = first.tm_year;
        target.tm_mon = first.tm_mon;
        target.tm_mday = std::min(local.tm_mday, next.tm_mday);
    }
    static const int hours[] = {-1, 7, 13, 23};
    if (timeId > 0 && timeId < 4) target.tm_hour = hours[timeId];
    target.tm_isdst = -1;
    return int64_t(std::mktime(&target) - now);
}

void update_game_clock()
{
    const int want = shell.hasGameClock ? shell.game_clock() * 10 + shell.game_season() : 0;
    if (want == clockApplied) return;
    clockApplied = want;
    pk_ndsm_set_clock_offset(game_clock_offset(want / 10, want % 10));
}

// SCENE SPEEDS (PlaybackPolicy.scene in the app, keep in sync): the scene from the field read - a menu screen, a battle,
// a text box, surfing, biking - and the speed its row picks, handed to the host, which paces it while FF is off.
// SPEED ON SCREEN: the host draws it (PD_ENV_SET_SPEED_CHIP).
int chipSent = -1;
void update_speed_chip()
{
    const int on = shell.settings.speedChip ? 1 : 0;
    if (!shell.hasSpeedChip || on == chipSent) return;
    chipSent = on;
    if (retro_environment_t env = pd_ds_environment()) env(PD_ENV_SET_SPEED_CHIP, &chipSent);
}

void update_scene_speed()
{
    if (!shell.hasSceneSpeeds) return;
    const int bits = fieldGame ? pk_ndsm_field_bits() : 0;
    int scene = -1;
    if (bits & PK_NDS_FIELD_MENU) scene = PD_SCENE_MENU;
    else if (bits & (PK_NDS_FIELD_BATTLE | PK_NDS_FIELD_BATTLE_INPUT)) scene = PD_SCENE_BATTLE;
    else if (bits & PK_NDS_FIELD_TEXT) scene = PD_SCENE_TEXT;
    else if ((bits & (PK_NDS_FIELD_LOCKED | PK_NDS_FIELD_AVATAR)) == PK_NDS_FIELD_AVATAR && (bits & PK_NDS_FIELD_SURF)) scene = PD_SCENE_SURF;
    else if ((bits & (PK_NDS_FIELD_LOCKED | PK_NDS_FIELD_AVATAR)) == PK_NDS_FIELD_AVATAR && (bits & PK_NDS_FIELD_BIKE)) scene = PD_SCENE_BIKE;
    const int pick = scene >= 0 ? shell.settings.sceneSpeed[scene] : 0;
    const int speed = pick > 0 && pick < PD_SCENE_SPEED_COUNT ? pick - 1 : -1; // SAME = GAME SPEED's
    if (speed == sceneSent) return;
    sceneSent = speed;
    if (retro_environment_t env = pd_ds_environment()) env(PD_ENV_SET_SCENE_SPEED, &sceneSent);
}

void update_shiny_odds()
{
    const bool on = shell.hasShinyOdds && shell.shinyOdds > 0;
    if (int(on) != shinyOddsSaid) {
        shinyOddsSaid = on;
        if (retro_environment_t env = pd_ds_environment()) {
            bool raised = on;
            env(PD_ENV_SET_SHINY_ODDS_ACTIVE, &raised);
        }
    }
    if (!on || !ram || !fieldGame) return;
    const DsShinyTarget target {fieldGame->gen == 5, fieldGame->fieldSystemPtr, fieldGame->battleTemplate,
                                uint32_t(fieldGame->offProcessManager), uint32_t(fieldGame->battleOverlay)};
    // The emulator's main RAM, written in place as the BOXES tab's moves write it (ds_box_move).
    ds_shiny_roll(const_cast<uint8_t*>(ram), ramSize, target, pd_shiny_odds[std::clamp(shell.shinyOdds, 0, PD_SHINY_ODDS_CHOICES - 1)], shinySeen, shinyRandom);
}

// TRADE EVOS: the carts the evolution helper was checked on and the builds with the US cart's code (DsTradeEvo.CARTS,
// DsBag.US_CODE_BUILDS in the app: keep in sync); hacks wait for the app's code proofs (DsRetailCode), Origin HeartGold
// has its own engine.
bool trade_evo_supported()
{
    static const struct { const char* code; int revision; } carts[] = {
        {"CPUE", 1}, {"IPKE", 0}, {"IPGE", 0}, {"IRBO", 0}, {"IRAO", 0}, {"IREO", 0}, {"IRDO", 0},
        {"CPUE", 0}, {"CPUE", 10}, {"IPKE", 10}, {"IPGE", 10},
        {"IPKD", 0}, {"IPGD", 0}, {"IPKF", 0}, {"IPGF", 0}, {"IPKI", 0}, {"IPGI", 0}, {"IPGS", 0},
    };
    if (!fieldGame || fieldGame->callSet == 7 || companionGame == DsGame::Unsupported) return false;
    for (const auto& c : carts) if (rom_is(c.code, c.revision)) return true;
    return false;
}

// What a trade evolution depends on: each slot's species, personality and held item.
uint64_t evo_party_key(const DsCompanion& current)
{
    uint64_t key = 1469598103934665603ull;
    for (const auto& mon : current.party) {
        for (const uint64_t v : {uint64_t(mon.species), uint64_t(mon.personality), uint64_t(mon.heldItem), uint64_t(mon.egg)})
            key = (key ^ v) * 1099511628211ull;
    }
    return key;
}

void clear_evolve_targets()
{
    for (int& t : shell.evolveTo) t = 0;
    evoParty = 0;
}

// TRADE EVOS (DsFieldActions.tradeEvolveTargets / tradeEvolve in the app): while the party's summary is up on a free
// field the engine says which Pokémon would evolve by trading (CHECK), and EVOLVE plays the game's own evolution scene
// (START), the companion closed for it.
void update_trade_evo()
{
    if (!shell.hasTradeEvo) return;
    if (evoJob) {
        const int status = pk_ndsm_action_status(evoJob);
        if (!status) return;
        uint32_t results[PK_NDS_MAX_RESULTS] = {};
        const bool ok = status > 0 && pk_ndsm_action_results(evoJob, results);
        evoJob = 0;
        if (evoChecking) {
            for (int i = 0; i < 6; ++i) {
                const bool real = ok && size_t(i) < snapshot.party.size() && !snapshot.party[i].egg;
                shell.evolveTo[i] = real ? int(results[PK_NDS_EVO_RESULT + 1 + i] & 0xFFFFu) : 0;
            }
            if (!ok) evoParty = 0;
            return;
        }
        const uint32_t code = ok ? results[PK_NDS_EVO_RESULT] : 0xFFu;
        clear_evolve_targets();
        if (code == PK_NDS_EVO_STARTED) {
            companionShown = false; // the game's scene plays on the field
            shell.summary = false;
        } else if (code == PK_NDS_EVO_NONE) say("It won't evolve by trading now.");
        else if (code == PK_NDS_EVO_MOVED) say("Your party has changed.");
        else say("EVOLVE is unavailable right now.");
        return;
    }
    const int request = shell.evolveRequest;
    shell.evolveRequest = -1;
    const bool open = shell.settings.tradeEvos && companionShown && shell.frame.tab == PD_TAB_PARTY && shell.summary &&
                      snapshot.valid && field_free();
    if (!open) {
        if (evoParty) clear_evolve_targets();
        return;
    }
    if (request >= 0 && size_t(request) < snapshot.party.size() && shell.evolveTo[request] > 0) {
        const uint32_t args[4] = {PK_NDS_EVO_START | (uint32_t(request) << 8), 0, snapshot.party[request].personality,
                                  uint32_t(snapshot.party.size())};
        evoJob = pk_ndsm_action(PK_NDS_ACTION_TRADE_EVO, args);
        evoChecking = false;
        if (!evoJob) say("EVOLVE is unavailable right now.");
        return;
    }
    const uint64_t key = evo_party_key(snapshot);
    if (key == evoParty && ++evoAge < 180) return;
    if (pcJob || flyJob || flyChecking) return;
    const uint32_t args[4] = {PK_NDS_EVO_CHECK, 0, 0, uint32_t(snapshot.party.size())};
    evoJob = pk_ndsm_action(PK_NDS_ACTION_TRADE_EVO, args);
    evoChecking = true;
    evoParty = key;
    evoAge = 0;
}

// NO HMS NEEDED's Gen 5 gate (DsHmFree.ownedMask): Black / White and their sequels have no badge check before a field
// move, so a move is stood in for only once the bag holds its HM (HM01-HM06, items 420-425). Gen 4 keeps its badges.
uint32_t hm_owned_mask(const DsCompanion& current)
{
    if (!ds_unova(companionGame)) return 0xFFFFFFFFu;
    uint32_t mask = 0;
    for (const auto& item : current.bag) if (item.id >= 420 && item.id < 426 && item.count > 0) mask |= 1u << (item.id - 420);
    return mask;
}

// Gen 5's destinations: every town whose arrival flag the save has set, as the app lists them (Gen5Field).
void gen5_destinations(const DsCompanion& current)
{
    const DsMapPoints points = ds_map_points(companionGame);
    for (size_t i = 0; i < points.count; ++i) {
        const int* point = points.row(i);
        const int bit = point[4] == 4 ? -1 : ds_map_mark_bit(companionGame, point);
        if (bit < 0 || (!shell.flightAnywhere && !(current.arrivals >> bit & 1))) continue;
        flyDestinations.push_back(FlyDestination {point[2], point[3], point[0], ds_place(point[0], companionGame)});
    }
}

// PC: the storage menu, as a Pokémon Center's PC opens it.
void open_pc()
{
    if (!field_free() || !pk_nds_call_supported(fieldGame)) {
        say("PC is unavailable here.");
        return;
    }
    const uint32_t args[4] = {};
    pcJob = pk_ndsm_action(PK_NDS_ACTION_PC, args);
    if (!pcJob) {
        say("PC is unavailable here.");
        return;
    }
    quickShown = false;
    holdFrames = 0;
}

void update_pc()
{
    if (!pcJob) return;
    const int status = pk_ndsm_action_status(pcJob);
    if (!status) return;
    uint32_t results[PK_NDS_MAX_RESULTS] = {};
    if (status < 0 || (fieldGame && fieldGame->gen == 5 && (!pk_ndsm_action_results(pcJob, results) || !results[1])))
        say("PC could not open here.");
    pcJob = 0;
}

// FLY: the party menu's own check first (may this place fly, which towns are unlocked), then the flight itself.
void open_fly()
{
    const DsCompanion current = read_party(); // before the field check: it can run a frame
    if (!field_free()) {
        say("Fly is available in the overworld.");
        return;
    }
    if (!current.valid) {
        say("Party data is unavailable.");
        return;
    }
    auto flyer = std::find_if(current.party.begin(), current.party.end(), [](const DsMon& mon) {
        return !mon.egg && std::find(mon.moves.begin(), mon.moves.end(), 19) != mon.moves.end();
    });
    // NO HMS NEEDED (HmFree.active in the app): with nobody knowing Fly, the first Pokémon that isn't an egg flies, in
    // Gen 5 once the bag holds HM02.
    if (flyer == current.party.end() && hm_fly(current))
        flyer = std::find_if(current.party.begin(), current.party.end(),
                             [](const DsMon& mon) { return mon.species > 0 && !mon.egg; });
    if (flyer == current.party.end()) {
        say("No one in your party knows Fly.");
        return;
    }
    flySlot = int(flyer - current.party.begin());
    flyPersonality = flyer->personality;
    flyDestinations.clear();
    const auto& spots = ds_fly_spots(companionGame);
    const uint32_t args[] = {fieldGame && fieldGame->gen != 5 ? uint32_t(ds_fly_spots(companionGame).size()) : 0u, 0,
                             0, 0};
    flyJob = pk_ndsm_action(PK_NDS_ACTION_FLY_CHECK, args);
    if (!flyJob) {
        say("Fly is unavailable here.");
        return;
    }
    flyChecking = true;
    quickShown = false;
    holdFrames = 0;
}

void update_fly()
{
    if (!flyJob) return;
    const int status = pk_ndsm_action_status(flyJob);
    if (!status) return;
    uint32_t results[PK_NDS_MAX_RESULTS] = {};
    const bool ok = status > 0 && pk_ndsm_action_results(flyJob, results);
    flyJob = 0;
    if (!flyChecking) {
        if (!ok || (fieldGame && fieldGame->gen == 5 && !results[1])) say("Fly could not start here.");
        return;
    }
    flyChecking = false;
    if (!ok || results[1]) {
        const char* message = "Fly is unavailable here.";
        if (ok && fieldGame && fieldGame->gen != 5 && results[1] == 2) message = "You need the badge to use Fly.";
        if (ok && fieldGame && fieldGame->gen != 5 && results[1] == 3) message = "You cannot Fly with a partner.";
        flyWhy = message;
        quickShown = true;
        return;
    }
    const DsCompanion current = ds_read_companion(ram, ramSize, companionGame);
    if (fieldGame && fieldGame->gen == 5) {
        gen5_destinations(current);
    } else {
        const auto& spots = ds_fly_spots(companionGame);
        for (size_t i = 0; i < spots.size(); ++i) {
            const auto& spot = spots[i];
            const bool open = shell.flightAnywhere || (ds_sinnoh(companionGame) // the game's own answer for each
                                  ? i + 2 < PK_NDS_MAX_RESULTS && results[i + 2] != 0
                                  : ds_fly_unlocked(current, spot));
            if (open) flyDestinations.push_back({spot.x, spot.z, spot.header, ds_place(spot.nameMap, companionGame)});
        }
    }
    if (flyDestinations.empty()) {
        flyWhy = "No Fly destinations unlocked";
        quickShown = true;
        return;
    }
    flySelected = 0;
    flyPicker = quickShown = true;
}

void confirm_fly()
{
    const DsCompanion current = read_party(); // before the field check: it can run a frame
    if (!field_free()) {
        say("Fly is unavailable here.");
        return;
    }
    if (flySlot < 0 || size_t(flySlot) >= current.party.size()) {
        say("Party data is unavailable.");
        return;
    }
    const DsMon& flyer = current.party[flySlot];
    if (flyer.personality != flyPersonality || flyer.egg ||
        (!hm_fly(current) && std::find(flyer.moves.begin(), flyer.moves.end(), 19) == flyer.moves.end())) {
        say("Your Fly user has changed.");
        return;
    }
    const FlyDestination& spot = flyDestinations[flySelected];
    const uint32_t args[] = {uint32_t(flySlot), uint32_t(spot.header),
                             fieldGame && fieldGame->gen != 5 ? uint32_t(spot.x) : 0u,
                             fieldGame && fieldGame->gen != 5 ? uint32_t(spot.y) : 0u};
    flyJob = pk_ndsm_action(PK_NDS_ACTION_FLY, args);
    if (!flyJob) {
        say("Fly is unavailable here.");
        return;
    }
    flyPicker = quickShown = false;
}

// REPEL: the kinds in the bag, then the game's own use of the one picked.
void open_repel()
{
    if (!field_free()) {
        say("Repel is available in the overworld.");
        return;
    }
    refresh();
    if (snapshot.repelSteps) {
        say("Repel is still active.");
        return;
    }
    repelCount = 0;
    for (const int id : repelItems) {
        const DsItem* item = bag_item(id);
        if (!item) continue;
        repelChoices[repelCount] = id;
        repelLabels[repelCount++] = std::string(ds_item(id, companionGame)) + " x" + std::to_string(item->count);
    }
    if (!repelCount) {
        say("No Repel in the Bag.");
        return;
    }
    repelPicker = true;
    repelSelected = 0;
}

void use_repel()
{
    using R = DsRepelResult;
    const R result = field_free()
                         ? ds_use_repel(ram, ramSize, companionGame, repelChoices[repelSelected],
                                        [](uint32_t addr, uint8_t value) { pk_ndsm_write(addr, &value, 1); })
                         : R::NotAvailable;
    if (result == R::Used) refresh();
    say(result == R::Used         ? "Repel used."
        : result == R::StillActive ? "Repel is still active."
        : result == R::NoneLeft    ? "No Repel in the Bag."
                                   : "Repel is unavailable here.");
}

// AUTO REFILL (RepelRefill.kt): a Repel under 20 steps gets another of its kind on top, without the game's stop. The
// direct bag and counter write is the app's useGen4Repel / useGen5Repel with topUp; the field is the game's alone.
void auto_refill()
{
    if (!shell.hasAutoRefill || !shell.settings.autoRefill || !ram || companionGame == DsGame::Unsupported) return;
    const int steps = snapshot.repelSteps;
    if (steps <= 0) { refillKind = refillPrev = 0; return; }
    if (refillPrev == 0) refillKind = steps <= 100 ? 79 : steps <= 200 ? 76 : 77;
    refillPrev = steps;
    if (steps > 20 || !field_free()) return;
    int kind = refillKind;
    if (!kind || !bag_item(kind))
        for (const int id : repelItems)
            if (bag_item(id)) { kind = id; break; }
    if (!kind) return;
    const DsRepelResult result = ds_use_repel(
        ram, ramSize, companionGame, kind,
        [](uint32_t addr, uint8_t value) { pk_ndsm_write(addr, &value, 1); }, true);
    if (result != DsRepelResult::Used) return;
    refillKind = kind;
    // The counter now holds what was left plus the kind's steps (capped at 255): keep the snapshot ahead of the next
    // read so a slow refresh never spends a second Repel on the same walk.
    snapshot.repelSteps = std::min(255, steps + (kind == 79 ? 100 : kind == 76 ? 200 : 250));
    repelFull = 0;
    refresh();
}

// The quick menu's tiles: the game's own PC, FLY and REPEL where it has them, WILD ENCOUNTERS and the companion.
int quick_items(quick_item* items)
{
    int count = 0;
    const bool field = field_free();
    const char* fieldWhy = field ? nullptr : "Overworld only";
    const bool canCall = pk_nds_call_supported(fieldGame);
    const bool hasRepel = std::any_of(std::begin(repelItems), std::end(repelItems),
                                      [](int id) { return bag_item(id) != nullptr; });
    if (canCall) items[count++] = quick_item {QUICK_PC, false, false, fieldWhy, 0, 0, nullptr};
    if (fly_supported())
        items[count++] = quick_item {QUICK_FLY, false, false,
                                     fieldWhy ? fieldWhy : !has_flyer() ? "No party member knows Fly" : flyWhy,
                                     0, 0, nullptr};
    if (companionGame != DsGame::Unsupported && !ds_diamond_pearl(companionGame))
        items[count++] = quick_item {QUICK_REPEL, false, false,
                                     fieldWhy ? fieldWhy : snapshot.repelSteps ? "Repel still active"
                                                                               : !hasRepel ? "No Repel in the Bag"
                                                                                           : nullptr,
                                     0, 0, nullptr};
    items[count++] = quick_item {QUICK_WILD, shell.settings.wildOff != 0, false, fieldWhy, 0, 0, nullptr};
    items[count++] = quick_item {QUICK_SAVE_STATE, false, false, nullptr, 0, 0, nullptr};
    items[count++] = quick_item {QUICK_LOAD_STATE, false, false,
                                 overlay_state_exists() ? nullptr : "No state saved yet", 0, 0, nullptr};
    items[count++] = quick_item {QUICK_FF, false, overlay_fast_forward(), nullptr, 0, 0, nullptr};
    if (hudHits.n > 0) items[count++] = quick_item {QUICK_HUD, false, false, nullptr, 0, 0, nullptr};
    items[count++] = quick_item {QUICK_COMPANION, false, false, nullptr, 0, 0, nullptr};
    return count;
}

// A slate tab under the top edge: what an action answered.
void draw_notice(uint32_t* out, int w, int h)
{
    pd_canvas c;
    pd_canvas_init(&c, w, h, out);
    const int scale = 2 * pd_text_width(notice.c_str()) <= w - 32 ? 2 : 1;
    const int boxW = std::min(w - 8, scale * pd_text_width(notice.c_str()) + 24), boxH = 16 * scale + 8;
    const int x = (w - boxW) / 2, y = 8;
    pd_round_rect(&c, x, y, boxW, boxH, 4, 0x182028);
    pd_round_rect(&c, x + 2, y + 2, boxW - 4, boxH - 4, 3, 0xf8f8f8);
    pd_round_rect(&c, x + 4, y + 4, boxW - 8, boxH - 8, 2, 0x283848);
    pd_clip(&c, x + 6, y + 4, boxW - 12, boxH - 8);
    pd_text_scaled(&c, x + 12, y + 4 - scale, notice.c_str(), 0xf8f8f8, 0x101820, scale);
    pd_unclip(&c);
}

// FPS / CPU over the game's corner (SETTINGS > FPS / CPU). One tick per composed frame, whether or not the companion
// covers it; CPU is this process's share of all the machine's cores over the same window. The first second shows zeroes
// while the window fills.
uint64_t perfLastMs = 0, perfLastKernel = 0, perfLastUser = 0;
int perfFrameCount = 0, perfFpsTenths = 0;
unsigned perfCpuPercent = 0;
#ifdef _WIN32
constexpr double PERF_CPU_TICKS_PER_SECOND = 1e7; // FILETIME's 100 ns ticks
uint64_t perf_now_ms() { return GetTickCount64(); }
void perf_cpu_ticks(uint64_t& kernelTicks, uint64_t& userTicks)
{
    FILETIME created {}, exited {}, kernel {}, user {};
    if (GetProcessTimes(GetCurrentProcess(), &created, &exited, &kernel, &user)) {
        kernelTicks = ((uint64_t) kernel.dwHighDateTime << 32) | kernel.dwLowDateTime;
        userTicks = ((uint64_t) user.dwHighDateTime << 32) | user.dwLowDateTime;
    }
}
unsigned perf_cpu_cores()
{
    SYSTEM_INFO info {};
    GetSystemInfo(&info);
    return info.dwNumberOfProcessors ? info.dwNumberOfProcessors : 1;
}
#elif defined(__SWITCH__)
// libnx has no getrusage and no process CPU time: the Switch's line shows the FPS alone (draw_perf).
constexpr double PERF_CPU_TICKS_PER_SECOND = 1e6;
uint64_t perf_now_ms()
{
    timespec now {};
    clock_gettime(CLOCK_MONOTONIC, &now);
    return (uint64_t) now.tv_sec * 1000 + (uint64_t) now.tv_nsec / 1000000;
}
void perf_cpu_ticks(uint64_t&, uint64_t&) {}
unsigned perf_cpu_cores() { return 1; }
#else
constexpr double PERF_CPU_TICKS_PER_SECOND = 1e6; // getrusage's microseconds
uint64_t perf_now_ms()
{
    timespec now {};
    clock_gettime(CLOCK_MONOTONIC, &now);
    return (uint64_t) now.tv_sec * 1000 + (uint64_t) now.tv_nsec / 1000000;
}
void perf_cpu_ticks(uint64_t& kernelTicks, uint64_t& userTicks)
{
    rusage usage {};
    if (getrusage(RUSAGE_SELF, &usage) == 0) {
        kernelTicks = (uint64_t) usage.ru_stime.tv_sec * 1000000 + (uint64_t) usage.ru_stime.tv_usec;
        userTicks = (uint64_t) usage.ru_utime.tv_sec * 1000000 + (uint64_t) usage.ru_utime.tv_usec;
    }
}
unsigned perf_cpu_cores()
{
    const long cores = sysconf(_SC_NPROCESSORS_ONLN);
    return cores > 0 ? (unsigned) cores : 1;
}
#endif
void perf_tick()
{
    const uint64_t now = perf_now_ms();
    uint64_t k = perfLastKernel, u = perfLastUser;
    perf_cpu_ticks(k, u);
    // A gap is a pause (a load, the game paused): start the window again rather than count it.
    if (!perfLastMs || now < perfLastMs || now - perfLastMs > 2000) {
        perfLastMs = now;
        perfLastKernel = k;
        perfLastUser = u;
        perfFrameCount = 0;
    }
    ++perfFrameCount;
    const uint64_t elapsed = now - perfLastMs;
    if (elapsed >= 1000) {
        perfFpsTenths = int((double) perfFrameCount * 10000.0 / (double) elapsed + 0.5);
        const double cores = perf_cpu_cores();
        const double cpu = (double) ((k - perfLastKernel) + (u - perfLastUser)) / PERF_CPU_TICKS_PER_SECOND;
        perfCpuPercent = (unsigned) std::clamp(int(cpu * 100.0 / ((double) elapsed / 1000.0) / cores + 0.5), 0, 100);
        perfFrameCount = 0;
        perfLastMs = now;
        perfLastKernel = k;
        perfLastUser = u;
    }
}
void draw_perf(std::vector<uint32_t>& frame, int w, int h)
{
    char text[48];
#ifdef __SWITCH__
    std::snprintf(text, sizeof text, "%d.%d FPS", perfFpsTenths / 10, perfFpsTenths % 10);
#else
    std::snprintf(text, sizeof text, "%d.%d FPS  CPU %u%%", perfFpsTenths / 10, perfFpsTenths % 10, perfCpuPercent);
#endif
    int scale = w >= 420 && h >= 280 ? 2 : 1;
    if (pd_text_width_scaled(text, scale) + 24 > w) scale = 1;
    const int textW = pd_text_width_scaled(text, scale);
    const int boxW = textW + 24, boxH = 16 * scale + 8;
    if (boxW > w || boxH > h) return;
    pd_canvas c;
    pd_canvas_init(&c, w, h, frame.data());
    const int x = w - boxW - 4, y = 4;
    pd_round_rect(&c, x, y, boxW, boxH, 4, 0x101820);
    pd_text_scaled(&c, x + 12, y + 4 - scale, text, 0xf8f8f8, 0x101820, scale);
}

// A HUD target the cursor picked: a party slot's summary, the map, the bag, the guide's HERE, the game's PC, or the
// companion itself, as the app's FieldHud does.
// A tile's action: what A on the selected tile (or a click on it) does.
void quick_activate()
{
    quick_item items[10] {};
    const int count = quick_items(items);
    if (count <= 0) return;
    quickSelected = std::clamp(quickSelected, 0, count - 1);
    const quick_item& item = items[quickSelected];
    if (item.why) return;
    switch (item.action) {
    case QUICK_PC: open_pc(); break;
    case QUICK_FLY: open_fly(); break;
    case QUICK_REPEL: open_repel(); break;
    case QUICK_WILD:
        shell.settings.wildOff = !shell.settings.wildOff;
        shell.save();
        pk_ndsm_set_wild_off(shell.settings.wildOff);
        quickShown = false;
        break;
    case QUICK_SAVE_STATE:
        quickShown = false;
        say(overlay_state_save() ? "State saved" : "State save failed");
        break;
    case QUICK_LOAD_STATE:
        quickShown = false;
        say(overlay_state_load() ? "State loaded" : "State load failed");
        break;
    case QUICK_FF: {
        quickShown = false;
        const bool on = !overlay_fast_forward();
        say(overlay_set_fast_forward(on) ? (on ? "Fast forward on" : "Fast forward off") : "Fast forward unavailable");
        break;
    }
    case QUICK_HUD:
        hudFocus = hud_first(&hudHits);
        quickShown = false;
        break;
    case QUICK_COMPANION: show_companion(); break;
    default: break;
    }
}

void hud_open_target(int target)
{
    if (target == HUD_PC) {
        open_pc();
        return;
    }
    if (target == HUD_COMPANION) {
        show_companion();
        return;
    }
    if (target == HUD_HUNT) { // HuntCount's tap: one more on a BY HAND hunt (its step), else the HUNT tab (below)
        pd_hunt* h = shell.hunt_going() ? pd_hunt_active() : nullptr;
        if (h && h->method == PD_HUNT_BY_HAND) {
            pd_hunt_add(h->step > 0 ? h->step : 1);
            shell.hunt_save();
            return;
        }
    }
    refresh();
    if (!snapshot.valid) return;
    show_companion();
    if (target >= HUD_SLOT && target < HUD_SLOT + int(snapshot.party.size())) {
        shell.frame.tab = PD_TAB_PARTY;
        shell.selected = target - HUD_SLOT;
        shell.summary = true;
        shell.page = shell.learnRow = 0;
    } else if (target == HUD_MAP || target == HUD_MAP_BUTTON) {
        shell.frame.tab = PD_TAB_MAP;
        shell.mapX = snapshot.mapX;
        shell.mapY = snapshot.mapY;
    } else if (target == HUD_WILD) {
        shell.frame.tab = PD_TAB_GUIDE;
        shell.frame.guidePage = int(GuidePage::Here);
        shell.guideLoadedPage = -1;
        pd_ui_guide_reset(&shell.frame);
    } else if (target == HUD_BALLS || target == HUD_REPEL || target == HUD_BAG) {
        shell.frame.tab = PD_TAB_BAG;
        shell.pocket = shell.scroll = 0;
        if (target == HUD_BALLS && !ds_unova(companionGame)) shell.pocket = DS_BAG_BALLS_TAB; // the balls' own pocket (Unova: in Items)
    } else if (target == HUD_HUNT) {
        shell.frame.tab = PD_TAB_HUNT;
    }
}

// The HUD's own 256x192 picture as the host takes it (PD_ENV_SET_HUD): ARGB, alpha 0 clear, the 24-bit colours the HUD
// draws opaque. The host places its quarters itself at SIZE's percentage, so SMALL and NORMAL keep the picture's own
// pixels at the box's corners rather than a resampled copy here.
void hud_native_copy(void)
{
    hudNative.assign(hudPixels.size(), 0);
    for (size_t i = 0; i < hudNative.size(); ++i) {
        const uint32_t p = hudPixels[i];
        if (p == QUICK_CLEAR) continue;
        const unsigned a = (p >> 24) ? (p >> 24) : 255;
        hudNative[i] = (a << 24) | (p & 0xFFFFFFu);
    }
}

// The DS HUD over the field: the party row, the minimap, the Poké Balls and Repel steps left, and the PC / BAG / WILD /
// COMPANION buttons, drawn at 256x192 and blended over the top screen's pixels in the picture (viewX / viewY). The scene
// policy keeps it to a calm, lit overworld, and the settings say whether it shows at all.
void draw_hud(std::vector<uint32_t>& frame, int w, int h)
{
    hudNativeOn = false;
    if (!viewShown || !shell.settings.hud || companionGame == DsGame::Unsupported || !scene.hud || scene.dark ||
        !field_free() || viewX < 0 || viewY < 0 || viewX + PK_NDS_W > w || viewY + PK_NDS_H > h) {
        hudHits.n = 0;
        hudFocus = -1;
        return;
    }
    if (!snapshot.valid) refresh();
    if (!snapshot.valid) {
        hudHits.n = 0;
        hudFocus = -1;
        return;
    }

    pd_snapshot party {};
    party.valid = true;
    party.partyCount = std::min<int>(PD_PARTY_SIZE, (int) snapshot.party.size());
    for (int i = 0; i < party.partyCount; ++i) {
        const DsMon& mon = snapshot.party[i];
        pd_mon& out = party.party[i];
        out.species = mon.egg ? PD_SPECIES_EGG : mon.species;
        out.level = mon.level;
        out.hp = mon.hp;
        out.maxHp = mon.maxHp;
        out.status = mon.status;
    }
    // The balls in the bag: Unova keeps them in Items, the earlier games in their own pocket.
    party.bagOk = true;
    auto& balls = party.bag[PD_POCKET_BALLS];
    for (const DsItem& item : snapshot.bag) {
        const bool unovaBall = (item.id >= 1 && item.id <= 16) || (item.id >= 492 && item.id <= 500) || item.id == 576;
        const bool ball = ds_unova(companionGame) ? unovaBall : item.pocket == 6;
        if (ball && balls.count < PD_POCKET_SLOTS)
            balls.items[balls.count++] = {uint16_t(item.id), uint16_t(item.count)};
    }
    const int steps = snapshot.repelSteps;
    if (!steps) repelFull = 0;
    else if (steps > repelFull) repelFull = hud_repel_full(steps);
    // WILD's badge: this map's species the dex hasn't caught yet (0 = all caught, and the number is what it counts from).
    const DsGuideHere encounters = ds_guide_here(snapshot, soulSilver);
    hudWild = encounters.count > 0 ? 0 : -1;
    if (hudWild >= 0) {
        bool counted[650] {};
        for (int i = 0; i < encounters.count; ++i) {
            const unsigned id = encounters.entries[i].species;
            if (!id || id >= 650 || counted[id]) continue;
            counted[id] = true;
            if (id >= snapshot.dexCaught.size() || !snapshot.dexCaught[id]) ++hudWild;
        }
    }

    hud_state state {steps, repelFull, pk_nds_call_supported(fieldGame), hudWild, hudFocus};
    state.repelItem = 79;
    hunt_hud(state);
    // For a host that draws it, at the window's own pixels with the full-detail parts; else the 256x192 picture's.
    DsHudWindow window;
    if (hudHost && hudEnv && !shell.hudMinimal)
        window = ds_hud_window(hudEnv, hudBoxX, hudBoxY, hudBoxW, hudBoxH, party, state, shell.settings, hudBoxW);
    hudNativePx = window.px;
    hudCanvasW = window.w;
    hudCanvasH = window.h;
    state.mini = !window.px && shell.settings.hudSize != PD_HUD_LARGE;
    state.compact = window.compact;
    state.noCompanion = shell.second.on;
    hudPixels.assign((size_t) hudCanvasW * hudCanvasH, QUICK_CLEAR);
    pd_canvas c;
    pd_canvas_init(&c, hudCanvasW, hudCanvasH, hudPixels.data());
    struct HudIcons { const pd_snapshot* party; bool small; };
    HudIcons hudIcons {&party, false};
    hud_ds_draw(&c, &party, &state, &shell.settings, &hudIcons,
                [](pd_canvas* canvas, void* ctx, const pd_mon* mon, int x, int y, bool) {
                    const HudIcons& hud = *static_cast<HudIcons*>(ctx);
                    const int slot = int(mon - hud.party->party);
                    if (slot < 0 || slot >= hud.party->partyCount) return;
                    const DsMon& captured = snapshot.party[slot];
                    const int size = hud.small ? 20 : 32;
                    if (hud.small) { x += 6; y += 5; }
                    const int id = captured.egg ? ds_egg_icon(companionGame) : captured.species;
                    if (id < 0 || size_t(id) >= icons.size() || icons[id].size() != 1024) {
                        if (companionGame != DsGame::Platinum) {
                            const char number[] = {char('1' + slot), 0};
                            pd_text(canvas, x + (size - 8) / 2, y + 8, number, 0xffffff, 0x282828);
                        }
                        return;
                    }
                    const std::vector<uint32_t>& art = icons[id];
                    for (int j = 0; j < size; ++j)
                        for (int i = 0; i < size; ++i) {
                            const uint32_t p = art[(j * 32 / size) * 32 + i * 32 / size];
                            if (p >> 24) pd_fill(canvas, x + i, y + j, 1, 1, p & 0xFFFFFFu);
                        }
                },
                [](pd_canvas* canvas, int id, int x, int y) {
                    if (id < 0 || size_t(id) >= hudItemIcons.size() || hudItemIcons[id].empty()) return false;
                    const std::vector<uint32_t>& art = hudItemIcons[id];
                    for (int row = 0; row < PD_ITEM_ICON; ++row)
                        for (int col = 0; col < PD_ITEM_ICON; ++col) {
                            const uint32_t p = art[(row * 32 / PD_ITEM_ICON) * 32 + col * 32 / PD_ITEM_ICON];
                            if (p >> 24) pd_fill(canvas, x + col, y + row, 1, 1, p & 0xFFFFFFu);
                        }
                    return true;
                },
                79, shell.hudMinimal, hudCanvasW, &hudHits, &ds_party_palette(companionGame));
    const DsMapPosition player = ds_map_position(snapshot);
    const bool mapShown = !shell.hudMinimal && !(shell.settings.hudHidden & (1 << PD_HUD_MAP));
    pd_area_minimap area {};
    if (mapShown && shell.area_minimap(snapshot, map, &area)) state.area = &area;
    if (mapShown && (state.area || (!map.background.empty() && player.x >= 0 && player.y >= 0)))
        hud_ds_minimap_parts(&c, &shell.settings, &state, ds_place(snapshot.map, companionGame),
                       [](pd_canvas* canvas, int x, int y, int mw, int mh) { ds_draw_minimap(canvas, snapshot, map, x, y, mw, mh); },
                       &hudHits);
    hud_focus_draw(&c, &hudHits, hudFocus);
    if (hudHits.n <= 0) hudFocus = -1;
    if (window.px) { // the top of what sits in the bottom right corner: the buttons, the balls and the steps left
        int top = hudCanvasH;
        for (int i = 0; i < hudHits.n; ++i)
            if (hudHits.at[i].x >= hudCanvasW / 2 && hudHits.at[i].y >= hudCanvasH / 2) top = std::min(top, hudHits.at[i].y);
        if (top < hudCanvasH) hudClearBottom = std::min(0.42, double(hudCanvasH - top + 4) / hudCanvasH);
    } else hudClearBottom = 0.19;
    // Over the picture: a HUD pixel's alpha is how much of it the game shows through, as the quick menu's. The 256x192
    // picture goes over the four corners of its box (the 1x top screen, scaled with the window), each quarter to its own
    // corner, so a ZOOM step never pulls the HUD toward the middle; SIZE sets the scale, a pixel the average of the
    // picture pixels it covers. The boxes are clipped to the picture.
    const int pct = pd_hud_pct(shell.settings.hudSize);
    const int bw = hud_quarter_base() * pct / 100, bh = hudBoxH * pct / 100;
    // A host that draws the HUD takes it at its own resolution instead (overlay_hud_native); the blend below is the same
    // picture for every other frontend.
    hudNativeOn = window.px || (bw >= 2 && bh >= 2);
    if (hudNativeOn) {
        hud_native_copy();
        hudNativePct = pct;
    }
    if (hudNativeOn && !hudHost)
        for (int qy = 0; qy < 2; ++qy)
            for (int qx = 0; qx < 2; ++qx) {
                const int sx0 = PK_NDS_W * qx / 2, sxe = PK_NDS_W * (qx + 1) / 2;
                const int sy0 = PK_NDS_H * qy / 2, sye = PK_NDS_H * (qy + 1) / 2;
                const int dx0 = hudBoxX + (qx ? hudBoxW - bw / 2 : 0), dxe = hudBoxX + (qx ? hudBoxW : bw / 2);
                const int dy0 = hudBoxY + (qy ? hudBoxH - bh / 2 : 0), dye = hudBoxY + (qy ? hudBoxH : bh / 2);
                const int sw = sxe - sx0, sh = sye - sy0, dqw = dxe - dx0, dqh = dye - dy0;
                for (int y = dy0; y < dye; ++y)
                    for (int x = dx0; x < dxe; ++x) {
                        if (x < 0 || y < 0 || x >= w || y >= h) continue;
                        const int ax = sx0 + (int) ((long) (x - dx0) * sw / dqw);
                        int bx = sx0 + (int) ((long) (x + 1 - dx0) * sw / dqw);
                        const int ay = sy0 + (int) ((long) (y - dy0) * sh / dqh);
                        int by = sy0 + (int) ((long) (y + 1 - dy0) * sh / dqh);
                        if (bx <= ax) bx = ax + 1;
                        if (by <= ay) by = ay + 1;
                        unsigned r = 0, g = 0, b = 0, sum = 0;
                        for (int sy = ay; sy < by; ++sy)
                            for (int sx = ax; sx < bx; ++sx) {
                                const uint32_t p = hudPixels[(size_t) sy * PK_NDS_W + sx];
                                if (p == QUICK_CLEAR) continue;
                                // ARGB where 0 means opaque (hud.c draws its icons in 24-bit colours).
                                const unsigned a = (p >> 24) ? (p >> 24) : 255;
                                r += ((p >> 16) & 0xFFu) * a;
                                g += ((p >> 8) & 0xFFu) * a;
                                b += ((p & 0xFFu) * a);
                                sum += a;
                            }
                        if (!sum) continue;
                        const unsigned a = sum / ((bx - ax) * (by - ay));
                        if (!a) continue;
                        uint32_t& old = frame[(size_t) y * w + x];
                        if (a >= 255) old = 0xFF000000u | (r / sum) << 16 | (g / sum) << 8 | (b / sum);
                        else {
                            const unsigned inv = 255 - a;
                            old = 0xFF000000u | (((((r / sum) * a) + ((old >> 16) & 0xFFu) * inv) / 255) << 16)
                                               | (((((g / sum) * a) + ((old >> 8) & 0xFFu) * inv) / 255) << 8)
                                               | ((((b / sum) * a) + (old & 0xFFu) * inv) / 255);
                        }
                    }
            }
}

// ---- BATTLE BUTTONS: the battle strip (the DSperate core's, linux/libretro-ds/pd_ds_libretro.cpp: keep the two in step) ----
// ONE SCREEN in a battle: the game's touch screen doesn't float in; its commands and moves are a strip over the text box
// rows of the top screen, the D-pad and A on it, each pick a tap on the game's own touch screen.
const DsBattleStyle* battleStyle = nullptr; // the game's look (ds_battle_style), null where it has none
DsBattleStrip strip;
DsBattleView stripView, stripBalls;
std::string stripName;
std::vector<uint32_t> stripArt;             // Platinum's own command / move art, copied off its touch screen
bool stripArtValid = false;
unsigned stripHeld = 0;                     // the keys the strip has taken, kept from the game until let go
int stripHold = 0, stripGrace = 0;          // frames the strip stays through a fade; presses ignored after a load
bool stripActive = false, stripInject = false, stripWasInBattle = false;
DsBattleTap stripTap;
bool tapsWere = false; // a pick is being pressed this frame, at pickTap
DsBattleTap pickTap;
DsNdsBattle battleControl; // the BATTLE tab's picks (battle_taps.h), over the strip's
constexpr unsigned kStripKeys = (1u << RETRO_DEVICE_ID_JOYPAD_A) | (1u << RETRO_DEVICE_ID_JOYPAD_B) |
                                (1u << RETRO_DEVICE_ID_JOYPAD_UP) | (1u << RETRO_DEVICE_ID_JOYPAD_DOWN) |
                                (1u << RETRO_DEVICE_ID_JOYPAD_LEFT) | (1u << RETRO_DEVICE_ID_JOYPAD_RIGHT);

void strip_clear()
{
    strip = {};
    stripView = stripBalls = {};
    stripName.clear();
    stripArtValid = false;
    stripHeld = 0;
    stripHold = 0;
    stripActive = stripInject = stripWasInBattle = false;
    stripTap = {};
}

bool strip_wanted(bool peek)
{
    const int layout = shell.one_screen() ? DS_ONE : shell.layout;
    return !shell.second.on && fieldGame && battleStyle && shell.battleStrip && layout == DS_ONE && !peek && !companionShown && !quickShown;
}

} // namespace

void overlay_set_achievements(const struct pd_achievements* achievements)
{
    shell.achievements = achievements;
}

void overlay_hud_box(int x, int y, int w, int h)
{
    hudBoxX = x;
    hudBoxY = y;
    hudBoxW = w < 1 ? 1 : w;
    hudBoxH = h < 1 ? 1 : h;
}
void overlay_hud_host(bool host, bool (*environment)(unsigned, void*))
{
    hudHost = host;
    hudEnv = environment;
}
double overlay_hud_clear(void) { return hudClearBottom; }
bool overlay_hud_windowed(void) { return hudNativePx > 0; }
bool overlay_hud_native(struct pd_hud* msg)
{
    if (!msg) return false;
    std::memset(msg, 0, sizeof *msg);
    if (!hudNativeOn || hudNative.empty()) return false;
    msg->pixels = hudNative.data();
    msg->src_w = hudCanvasW;
    msg->src_h = hudCanvasH;
    msg->x = hudBoxX;
    msg->y = hudBoxY;
    msg->w = hudBoxW;
    msg->h = hudBoxH;
    msg->pct = hudNativePct;
    msg->px = hudNativePx;
    msg->active = 1;
    return true;
}
bool overlay_status(struct pd_status_bar* msg)
{
    if (!msg) return false;
    if (!companionShown && !quickShown && companionGame != DsGame::Unsupported && (tick % 30 == 0 || !snapshot.valid)) refresh();
    std::memset(msg, 0, sizeof *msg);
    const char* place = snapshot.valid ? ds_place(snapshot.map, companionGame) : nullptr;
    msg->place = place && *place && *place != '?' ? place : nullptr;
    msg->money = snapshot.valid && snapshot.money >= 0 ? snapshot.money : -1;
    msg->enabled = shell.settings.statusBar;
    msg->active = !companionShown && !quickShown;
    return true;
}
static bool steadyHost;
void overlay_ff_steady_host(bool host) { steadyHost = shell.hasFfSteady = host; }
bool overlay_ff_audio() { return steadyHost ? !shell.settings.ffMusicOff : shell.settings.ffAudio; }
bool overlay_ff_steady() { return steadyHost && shell.settings.ffMusicSteady && !shell.settings.ffMusicOff; }
unsigned overlay_companion_button() { return shell.companion_id(); }
int overlay_screen_button() { return shell.screen_id(); }
bool overlay_auto_run(unsigned padMask)
{
    // AUTO-RUN (layout.h's ds_auto_run): B held for the player while the field lets them run, never under a menu or a
    // job the game's own functions are running.
    if (!shell.autoRun || companionShown || quickShown || pcJob || flyJob || flyChecking) return false;
    static const unsigned dirs = (1u << RETRO_DEVICE_ID_JOYPAD_UP) | (1u << RETRO_DEVICE_ID_JOYPAD_DOWN) |
                                 (1u << RETRO_DEVICE_ID_JOYPAD_LEFT) | (1u << RETRO_DEVICE_ID_JOYPAD_RIGHT);
    return ds_auto_run(pk_ndsm_field_bits(), (padMask & dirs) != 0,
                       (padMask & (1u << RETRO_DEVICE_ID_JOYPAD_A)) != 0);
}
bool overlay_wide() { return shell.settings.aspect != PD_ASPECT_ORIGINAL; }
bool overlay_look_around() { return shell.lookAround; }
int overlay_companion_view() { return shell.companionView; }
int overlay_ds_resolution() { return std::clamp(shell.dsResolution, 0, 7); }
bool overlay_shader_message(struct pd_shaders* msg)
{
    if (!msg || !shell.hasShaders) return false;
    msg->filter = std::clamp(shell.shaderFilter, 0, 4);
    msg->grid = std::clamp(shell.shaderGrid, 0, 2);
    msg->gbaColors = shell.gbaColors ? 1 : 0;
    msg->unlit = shell.unlitScreen ? 1 : 0;
    // The companion and the quick menu are UI: SHADERS draws over them only with ON COMPANION, as the app's do.
    msg->apply = (!companionShown && !quickShown) || shell.companionShaders;
    return true;
}
int overlay_ds_layout() { return std::clamp(shell.layout, 0, DS_LAYOUTS - 1); }
bool overlay_single_screen() { return shell.one_screen(); }
bool overlay_swap_screens() { return shell.swap_screens(); }
bool overlay_touch_stretch() { return shell.settings.touchStretch; }
int overlay_style() { return std::clamp(shell.settings.overlay, 0, 2); }
int overlay_side_bars() { return std::clamp(shell.settings.sideBars, 0, 2); }
bool overlay_hunt_load_held() { return shell.hunt_going() && pd_hunt_load_held(wall_ms()); }
void overlay_hunt_loaded() { shell.hunt_state_loaded(); }
void overlay_hunt_close()
{
    shell.hunt_save();
    ds_hunt_hooks(DsGame::Unsupported, nullptr);
}
bool overlay_auto_zoom() { return shell.settings.autoZoom; }
int overlay_zoom() {
    const int zoom = shell.settings.zoom;
    return zoom < 0 ? 0 : zoom > 3 ? 3 : zoom;
}
void overlay_load(const char* romPath, const char* saveDir)
{
    overlay_reset();
    ram = pk_ndsm_main_ram();
    ramSize = pk_ndsm_main_ram_size();
    shell.gameId.clear();

    std::vector<uint8_t> itcmKept; // a hack's own ITCM code, none for every other cart
    std::vector<uint8_t> rom;
    if (FILE* f = romPath ? fopen(romPath, "rb") : nullptr) {
        fseek(f, 0, SEEK_END);
        const long size = ftell(f);
        fseek(f, 0, SEEK_SET);
        if (size > 0) {
            rom.resize((size_t) size);
            if (fread(rom.data(), 1, rom.size(), f) != rom.size()) rom.clear();
        }
        fclose(f);
    }
    uint32_t romCrc = rom.empty() ? 0 : crc32_of(rom.data(), rom.size());
    if (rom.size() >= 512) {
        unsigned char digest[20];
        SHA1_CTX context;
        SHA1Init(&context);
        SHA1Update(&context, rom.data(), (uint32_t) rom.size());
        SHA1Final(digest, &context);
        char hex[41];
        for (int i = 0; i < 20; ++i) std::snprintf(hex + 2 * i, 3, "%02x", digest[i]);
        // ds_open_cart, as the Linux DS core: a language port in pd_ds_data::ports reads as its US game with the port's
        // own globals (German White had no companion on Windows: GitLab #5).
        const char* id = ds_open_cart(hex, rom);
        shell.gameId = hex; // SETTINGS FOR: this cart's own settings file, by the file's SHA-1
        supported = std::strcmp(id, pd_ds_data::sha1) == 0;
        soulSilver = std::strcmp(id, pd_ds_data::soulSilverSha1) == 0;
        companionGame = ds_companion_cart(id, rom);
        ds_use_names(ds_name_lines(rom, companionGame));
        pd_font_names_set(pd_names_font, pd_names_font_count);
        fieldGame = pk_nds_field_game_rom(rom.data(), (uint32_t) rom.size());
        // Boundless Black 2's own code sits where our PC / FLY jobs go: the core puts the cart's bytes back after each one
        // and over a loaded state's (the app's DsWildRates.itcmKeep). A cart that doesn't give them up gets no jobs.
        if (pk_nds_boundless_black2(rom.data(), (uint32_t) rom.size())) {
            itcmKept = pk_nds_itcm_image(rom.data(), rom.size(), PK_NDS_ITCM_KEEP_ADDR, PK_NDS_ITCM_KEEP_LEN);
            if (itcmKept.empty()) fieldGame = nullptr;
        }
        // BATTLE BUTTONS: the strip in the game's own look, where there is one (as the DSperate core picks it).
        // By the cart [id] reads as (a language version's is its US game); a hack's from the game it runs as, with its own names.
        ds_battle_use_retail();
        battleStyle = fieldGame ? ds_battle_style(id) : nullptr;
        if (!battleStyle) battleStyle = ds_battle_use_cart(rom, fieldGame, (const char*) rom.data() + 12);
        // PD_DS_OVERLAY: which ROM the companion took, and the digest it read (a dump it doesn't know gets no tabs).
        static const bool log = std::getenv("PD_DS_OVERLAY") != nullptr;
        if (log)
            fprintf(stderr, "overlay: sha1 %s companion %d field %s\n", id, (int) companionGame,
                    fieldGame ? fieldGame->name : "none");
        if (companionGame != DsGame::Unsupported) {
            map = ds_map_art(rom, companionGame);
            icons = ds_party_icons(rom, companionGame);
            ds_hunt_hooks(companionGame, &icons);
            dexArt = ds_dex_art(rom, companionGame);
            hudItemIcons = ds_hud_item_icons(rom, companionGame);
            ds_item_icon_hook(&hudItemIcons);
            ds_battle_set_base_pp(ds_move_base_pp(rom, companionGame));
            ds_use_moves(companionGame, ds_companion_moves(rom, companionGame), ds_companion_abilities(rom, companionGame));
        }
    }
    pk_nds_keep_itcm(PK_NDS_ITCM_KEEP_ADDR, itcmKept.empty() ? nullptr : itcmKept.data(), (uint32_t) itcmKept.size());
    // The desktop's picture can EXPAND and ZOOM (the wide renderer): the companion's SETTINGS gain the app's ASPECT,
    // ZOOM and AUTO ZOOM IN rows (the Linux DS core doesn't set this and keeps its own list). The melonDS core also has
    // DS CPU BOOST and the app's native EXP SHARE / AUTO REFILL. BATTLE BUTTONS is the strip where the game has a look for
    // it (ds_battle_style); the DSperate core's battle list row (Battles) stays out.
    shell.hasExpand = true;
    shell.hasCpuBoost = true;
    shell.hasSmooth = shell.hasBattleZoom = true; // DS 60 FPS and BATTLE ZOOM: the engine's (pk_nds_smooth.cpp)
    // Diamond / Pearl's Repel counter isn't known: no AUTO REFILL and no REPEL there, as in the app.
    shell.hasAutoRefill = fieldGame != nullptr && !ds_diamond_pearl(companionGame);
    // Boundless Black 2 shares its EXP itself, by code of its own.
    shell.hasExpShare = fieldGame != nullptr && companionGame != DsGame::Boundless;
    shell.hasBattleStrip = battleStyle != nullptr;
    shell.hasAutoBattles = false;
    shell.isMelonds = true;
    strip_clear();
    shell.hasStatusBar = true; // PD_ENV_SET_STATUS_BAR: the Windows host draws the strip itself
    shell.hasPerf = true;      // FPS / CPU is drawn into this core's frame
    shell.hasFfAudio = true;   // the audio batch is silenced while the host fast-forwards
    shell.hasFfSteady = steadyHost;
    shell.hasPenSpeed = false; // the mouse is the stylus: there is no D-pad pen cursor to set a speed for
    // The desktop's own rows: the host draws SHADERS at the window's pixels, EXPAND's picture pans (LOOK AROUND), the
    // companion sits in a window or a side panel, and the DS's 3D can run on a GPU renderer (DS RESOLUTION).
    shell.hasShaders = true;
    shell.hasLookAround = true;
    shell.hasCompanionView = true;
    shell.hasDsResolution = pk_nds_gpu_supported() != 0;
    shell.hasFlightArea = fly_supported();
    shell.hasShinyAlert = fieldGame != nullptr && companionGame != DsGame::Unsupported;
    shell.hasHmFree = hm_free_supported();
    shell.hasLevelCap = level_cap_supported();
    shell.hasTradeEvo = trade_evo_supported();
    cheats_load(saveDir, romCrc); // before shell.init, which keeps the host's flags
    shell.hasShinyOdds = shiny_odds_supported();
    shell.hasGameClock = companionGame != DsGame::Unsupported; // melonDS's clock (pk_ndsm_set_clock_offset)
    { // SCENE SPEEDS: a host that paces them (pokedaisy-linux answers the probe) and a game whose field the engine reads
        retro_environment_t env = pd_ds_environment();
        shell.hasSpeedChip = env && env(PD_ENV_SET_SPEED_CHIP, nullptr);
        shell.hasSceneSpeeds = fieldGame && env && env(PD_ENV_SET_SCENE_SPEED, nullptr);
    }
    // ACHIEVEMENT POPUPS / PROGRESS POPUPS: the host's RetroAchievements switches, when its client answers.
    shell.hasRaPopups = shell_ra_popups(shell.raPopups, false);
    // The field HUD starts on, like the GB / GBA cores and the manual. A DS settings file with hud=0 keeps it off.
    shell.boxMoveFn = [](int action, int party, int box, int slot, std::string& why) {
        if (const char* refused = box_move_refused(action, party, box, slot)) {
            why = refused;
            return false;
        }
        settle_party();
        if (!field_free()) return false;
        return ds_box_move(ram, ramSize, companionGame, action, party, box, slot, why, &shell.dexArt);
    };
    shell.init(saveDir ? saveDir : "", 0, true);
    shell.raPopupsFn = shell_ra_popups;
    shell.playbackFn = shell_playback;
    shell_playback(shell.playback, false);
    shell.settings.gameSpeed = shell.playback.gameSpeed; // GAME SPEED lives in the host's settings too
    shell.ffFn = shell_ff;
    shell.appPrefsFn = shell_app_prefs;
    shell.sync_app_prefs();
    shell.openUrlFn = shell_open_url;
    shell.hasLinks = shell_links();
    shell.soundFn = shell_sound;
    shell.hasSound = shell_sound(-1);
    shell.set_game(companionGame, soulSilver);
    shell.open_areas(romPath);
    // The BATTLE tab's FIGHT / BAG / POKéMON / RUN, LAST BALL and ONE-TAP MOVES, on a game whose battle is read.
    battleControl.reset(fieldGame, read_word);
    tapsWere = false;
    shell.battleControl = fieldGame && !fieldGame->battleManagerPtr && companionGame != DsGame::Unsupported ? &battleControl : nullptr;
    shell.lastBall = 0;
    shell.lastBallLoaded = false;
    shell.ballsWere.clear();
    shell.hasOneTap = shell.battleControl != nullptr;
    shell.dexArt = std::move(dexArt);
    pk_ndsm_set_wild_off(shell.settings.wildOff);
    cheats_apply(); // the file was read before shell.init, which keeps hasCheats
    refresh();
}

void overlay_companion_window(bool host, int panelW, int panelH)
{
    compW = compH = 0;
    int w = 0, h = 0;
    // Only for COMPANION VIEW > WINDOW: SIDE PANEL keeps the companion in this core's own frame, beside the game.
    if (host && shell.companionView == 0 && pd_companion_size(panelW, panelH, 640, 480, &w, &h)) {
        compW = w;
        compH = h;
    }
}

void overlay_companion_native(pd_companion* msg)
{
    *msg = pd_companion {};
    if (!companionShown || compW <= 0 || compPixels.size() != (size_t) compW * compH * compFine * compFine) return;
    msg->pixels = compPixels.data();
    msg->src_w = compW * compFine;
    msg->src_h = compH * compFine;
    msg->active = 1;
}

void overlay_companion_reply(const pd_companion& reply) { compReply = reply; }

void overlay_companion_look(bool (*env)(unsigned, void*))
{
    lookEnv = env;
    if (!env) pd_look_lend_end(&lookLent);
}

int overlay_front_press() { return shell.take_front_press(); }

void overlay_front_rows(const pd_front_rows& rows)
{
    shell.set_front_rows(rows.count, rows.label, rows.value, rows.group);
    if (rows.open_settings) {
        companionShown = true;
        quickShown = flyPicker = repelPicker = false;
        hudFocus = -1;
        shell.open_front_rows();
        refresh();
    }
}

void overlay_reset()
{
    shinyWildCounted = false;
    companionShown = quickShown = false;
    compTouchWas = compDimHeld = false;
    holdFrames = 0;
    quickSelected = 0;
    quickW = quickH = 0;
    snapshot = DsCompanion {};
    tick = 0;
    pcJob = flyJob = evoJob = 0;
    shinySeen[0] = shinySeen[1] = ~0ull;
    shinyOddsSaid = -1;
    clockApplied = -1;
    sceneSent = -2;
    chipSent = -1;
    clear_evolve_targets();
    shell.evolveRequest = -1;
    flyChecking = false;
    flyWhy = nullptr;
    flyPicker = repelPicker = false;
    flyDestinations.clear();
    flySlot = -1;
    repelCount = repelSelected = 0;
    noticeFrames = 0;
    notice.clear();
    scene.reset();
    strip_clear();
    stripGrace = 4; // a press held through the load isn't a pick on the strip that comes back
    hudPixels.clear();
    hudHits.n = 0;
    hudFocus = -1;
    hudWild = -1;
    repelFull = 0;
    refillKind = refillPrev = 0;
    frameFieldBits = 0;
    reset_patches();
}

// The cart's file, held for its AREA maps: let go with the game.
void overlay_areas_close() { shell.open_areas(nullptr); }
bool overlay_open() { return companionShown; }

bool overlay_tap_held() { return tapTaken || compDimHeld; }

bool overlay_menu_open() { return companionShown || quickShown; }

void overlay_web(bool on) { webOn = on; }

void overlay_second_ask(int& single, int& swap)
{
    single = shell.second.wantSingle;
    swap = shell.second.wantSwap;
}

void overlay_second(bool has, bool on, bool single, bool swap)
{
    shell.second = {has, on, single, swap, -1, -1};
}

bool overlay_dual_panel(std::vector<uint32_t>& pixels, int w, int h)
{
    if (w <= 0 || h <= 0) return false;
    pixels.assign((size_t) w * h, 0xFF000000u);
    pd_canvas c;
    pd_canvas_init(&c, w, h, pixels.data());
    shell.draw(&c, snapshot, companionGame != DsGame::Unsupported, map, icons);
    return true;
}

void overlay_close_companion() { companionShown = false; }

bool overlay_web_panel(std::vector<uint32_t>& pixels, int& w, int& h)
{
    // The same 341 x 256 the Windows companion itself is laid out for: the page never changes shape when the PC opens
    // or closes its own.
    w = 341;
    h = 256;
    pixels.assign((size_t) w * h, 0xFF000000u);
    pd_canvas c;
    pd_canvas_init(&c, w, h, pixels.data());
    shell.draw(&c, snapshot, companionGame != DsGame::Unsupported, map, icons);
    return true;
}

void overlay_web_touch(int x, int y, bool down)
{
    shell.touch(x, y, down);
}

bool overlay_touch_screen()
{
    return scene.touch && !scene.bottomBlank && !overlay_two_screen_app();
}

// HeartGold / SoulSilver's summary and the other pages that own both screens (the PC, ...): the app's ONE SCREEN lays
// them side by side, and so does the core, rather than floating the touch screen over the page behind it (the
// summary's stats, nature and met place were covered by its moves and party).
bool overlay_two_screen_app()
{
    return ds_dual_screen_app(frameFieldBits);
}

// The Dowsing Machine is on the touch screen while the player walks: ONE SCREEN keeps it in the corner, as the app does.
bool overlay_touch_beside()
{
    return scene.beside;
}

bool overlay_battle()
{
    return (frameFieldBits & PK_NDS_FIELD_BATTLE) != 0;
}

void overlay_view(int topX, int topY, bool topShown)
{
    viewX = topX;
    viewY = topY;
    viewShown = topShown;
}

bool overlay_pointer(int x, int y, bool down, int hudX, int hudY)
{
    // PD_DS_POINTER: the presses as the overlay reads them, for a frontend whose mouse can't be felt on the window.
    static const bool log = std::getenv("PD_DS_POINTER") != nullptr;
    if (log && down && !pointerDown)
        fprintf(stderr, "overlay pointer: %d,%d hud %d view %d,%d hit %d,%d quick %d\n", x, y, (int) hudHits.n, viewX,
                viewY, (int) (x - viewX), (int) (y - viewY), (int) quickShown);
    const bool press = down && !pointerDown;
    bool consumed = false;
    // The companion has the picture and the pointer: every press is its own (a tab, a row, a button, the gear), and the
    // game's touch screen never sees one.
    if (companionShown && compW > 0) {
        // A window: the host's mouse over it, in the window's own pixels; a press on the dimmed game beside it closes it.
        const bool on = compReply.ptr_valid && compReply.ptr_down;
        if (on && !compTouchWas && !compDimHeld && !compReply.ptr_inside) {
            compDimHeld = true;
            companionShown = false;
        } else if (on && (compReply.ptr_inside || compTouchWas) && !compDimHeld) {
            shell.touch(compReply.ptr_x - PD_COMPANION_PAD, compReply.ptr_y - PD_COMPANION_PAD, true);
            compTouchWas = true;
        } else if (!on && compTouchWas) {
            shell.touch(compReply.ptr_x - PD_COMPANION_PAD, compReply.ptr_y - PD_COMPANION_PAD, false);
            compTouchWas = false;
        }
        if (!on) compDimHeld = false;
        pointerDown = down;
        return true;
    }
    if (compDimHeld) { // the press that closed the window stays out of the game until it's let go
        if (!down) compDimHeld = false;
        pointerDown = down;
        return true;
    }
    if (companionShown) {
        shell.touch(x / fillFine, y / fillFine, down); // a picture drawn finer: its pixels back to units
        pointerDown = down;
        return true;
    }
    // So does the tap that closed the quick menu or opened the PC from the HUD: the game's touch screen may be under it.
    if (!down) tapTaken = false;
    if (tapTaken && !quickShown) {
        pointerDown = down;
        return true;
    }
    // The quick menu has the picture and the pointer: a tile runs it, a list row picks it, a click elsewhere closes the
    // menu (as the app's tap anywhere else does).
    if (quickShown) {
        consumed = true;
        if (press) {
            if (repelPicker) {
                const int row = quick_list_hit(x, y);
                if (row >= 0) {
                    repelSelected = std::clamp(row, 0, std::max(0, repelCount - 1));
                    use_repel();
                    repelPicker = quickShown = false;
                } else {
                    repelPicker = false;
                }
            } else if (flyPicker) {
                const int row = quick_list_hit(x, y);
                if (row >= 0) {
                    flySelected = std::clamp(row, 0, std::max(0, int(flyDestinations.size()) - 1));
                    confirm_fly();
                } else {
                    flyPicker = false;
                }
            } else {
                const int tile = quick_hit(x, y);
                if (tile >= 0) {
                    quickSelected = tile;
                    quick_activate();
                } else {
                    quickShown = false;
                }
            }
        }
    } else if (!companionShown && hudHits.n > 0 && viewShown) {
        // The HUD's own pixels take the click (and the touch screen doesn't): its hit boxes are in its own 256x192
        // space, its picture over the four corners of its box at SIZE's scale (draw_hud's blend).
        const int pct = pd_hud_pct(shell.settings.hudSize);
        const int bw = hud_quarter_base() * pct / 100, bh = hudBoxH * pct / 100, qw = bw / 2, qh = bh / 2;
        int hx = -1, hy = -1;
        bool over = bw >= 2 && bh >= 2 && hudX >= hudBoxX && hudY >= hudBoxY && hudX < hudBoxX + hudBoxW &&
                    hudY < hudBoxY + hudBoxH;
        if (hudNativePx) { // the host's answer is on the HUD's own picture (PD_ENV_GET_HUD_POINTER)
            over = hudX > 0 && hudY > 0 && hudX < 0xFFFE && hudY < 0xFFFE; // clamped to the ends outside it
            hx = (int) ((long) hudX * hudCanvasW / 0xFFFE);
            hy = (int) ((long) hudY * hudCanvasH / 0xFFFE);
        } else if (over) {
            const int lx = hudX - hudBoxX, ly = hudY - hudBoxY;
            if (lx < hudBoxW / 2) {
                over = lx < qw;
                hx = lx * (PK_NDS_W / 2) / qw;
            } else {
                const int ox = hudBoxW - qw;
                over = lx >= ox;
                hx = PK_NDS_W / 2 + (lx - ox) * (PK_NDS_W - PK_NDS_W / 2) / qw;
            }
            if (over) {
                if (ly < hudBoxH / 2) {
                    over = ly < qh;
                    hy = ly * (PK_NDS_H / 2) / qh;
                } else {
                    const int oy = hudBoxH - qh;
                    over = ly >= oy;
                    hy = PK_NDS_H / 2 + (ly - oy) * (PK_NDS_H - PK_NDS_H / 2) / qh;
                }
            }
        }
        if (over) {
            consumed = true;
            if (press) {
                for (int i = 0; i < hudHits.n; ++i) {
                    const auto& at = hudHits.at[i];
                    if (hx >= at.x && hx < at.x + at.w && hy >= at.y && hy < at.y + at.h) {
                        hudFocus = -1;
                        hud_open_target(at.id);
                        // The press that opened the window is still down on its next frame, often below the window's
                        // edge (WILD, BAG): held, so it doesn't count as a press on the dim that closes it (GitLab #6).
                        if (companionShown) compDimHeld = true;
                        break;
                    }
                }
            }
        }
    }
    if (press && consumed) tapTaken = true;
    pointerDown = down;
    return consumed;
}

bool overlay_wheel(int notches, bool second)
{
    if (!notches) return false;
    if (companionShown || second) {
        shell.wheel(notches);
        return true;
    }
    return false;
}

void overlay_tick(int fieldBits)
{
    frameFieldBits = fieldBits;
    if (noticeFrames) --noticeFrames;
    ds_text_tick();
    update_pc();
    update_fly();
    update_trade_evo();
    update_shiny_odds();
    update_game_clock();
    update_scene_speed();
    update_speed_chip();
    if (cheatsIn != (shell.hasCheats && shell.settings.cheats && !cheatLengths.empty())) cheats_apply();
    // The game's own command and move panels float in with the rest of its touch screens, as they do with the app's ONE
    // SCREEN layout, unless BATTLE BUTTONS' strip has them; while a move is being committed from the strip the stale move
    // panel stays off the screen (the bag and party keep their fade).
    int displayBits = fieldBits;
    if ((fieldBits & PK_NDS_FIELD_BATTLE) && strip.moveCommitFrames > 0 && !(fieldBits & PK_NDS_FIELD_TOUCH_FADES))
        displayBits &= ~(PK_NDS_FIELD_TOUCH | PK_NDS_FIELD_TOUCH_BATTLE_MENU);
    scene.tick(displayBits, one_colour(pk_ndsm_top()), one_colour(pk_ndsm_bottom()), !stripActive);
    ++tick;
    // FF MODE > SMART: tell the host when the game waits for the player, so FF runs at 1x there.
    if (retro_environment_t env = pd_ds_environment()) {
        bool ffWait = !shell.settings.ffNormal && shell.battle.valid && shell.battle.inBattle;
        if (!ffWait && !shell.settings.ffNormal && fieldGame) ffWait = !field_free(fieldBits);
        env(PD_ENV_SET_FF_WAIT, &ffWait);
    }
    // DS CPU BOOST is the engine's own setting: it applies to every DS game, companion or not. WILD ENCOUNTERS needs
    // the field read, so it stays with the game's field.
    pk_ndsm_set_cpu_boost(shell.cpuBoost);
    pk_ndsm_set_smooth(shell.dsSmooth);
    pk_ndsm_set_battle_zoom(shell.battle_zoom_works() ? shell.battle_zoom_percent() : 100);
    if (fieldGame && companionGame != DsGame::Unsupported)
        pk_ndsm_set_wild_off(shell.settings.wildOff);
    // NUZLOCKE follows the run while the companion is closed too: a save / battle read every half second, only while the
    // run is on. It never writes the game, only its own file beside the save.
    if (shell.nuzOn && companionGame != DsGame::Unsupported && (tick % 30) == 0) {
        refresh();
        shell.nuz_tick(snapshot, shell.battle);
    }
    // SHINY HUNT: a hunt going counts from the save and battle reads once a second (the companion closed too).
    if (companionGame != DsGame::Unsupported && (tick % 60) == 0 && shell.hunt_going()) {
        refresh();
        const pd_hunt_found f = shell.hunt_tick(snapshot, shell.battle, wall_ms());
        if (f.any) {
            char text[160];
            const char* name = ds_species(f.species, companionGame);
            if (f.repeat) std::snprintf(text, sizeof text, "Same %s as last time: wait a moment longer before you go", name);
            else if (f.phase) std::snprintf(text, sizeof text, "SHINY %s! A phase after %d: the hunt goes on", name, f.count);
            else std::snprintf(text, sizeof text, "SHINY %s! Found after %d", name, f.count);
            if (!f.repeat) { // fast-forward stops for a shiny, as SHINY ALERT
                bool off = false;
                if (shell.ffFn) shell.ffFn(off, true);
                shell.ff = false;
            }
            say(text);
        }
    }
    // EXP SHARE's mask and AUTO REFILL's step count are live reads: keep the snapshot fresh for them even when the
    // companion, the HUD and the quick menu are all closed.
    // LEVEL CAP follows NEXT BOSS (the save's flags), and Gen 5's NO HMS NEEDED the HMs in the bag: both read too.
    const bool capOn = shell.hasLevelCap && shell.settings.levelCap;
    const bool hmOn = shell.hasHmFree && shell.settings.noHms;
    const bool autoRead = shell.settings.autoRefill || shell.expShare != 0 || capOn || (hmOn && ds_unova(companionGame));
    if (autoRead && companionGame != DsGame::Unsupported && (tick % 30) == 0) refresh();
    const bool hudUp = shell.settings.hud && scene.hud && !scene.dark && companionGame != DsGame::Unsupported;
    // SHINY ALERT watches the fight even with every panel closed: the battle read is what knows the foe.
    const bool shinyWatch = shell.settings.shinyAlert && (fieldBits & PK_NDS_FIELD_BATTLE) != 0;
    const bool battleWatch = (shell.settings.bossRetry || shell.settings.lowHpBeep || shell.settings.lastBall) &&
                             (fieldBits & PK_NDS_FIELD_BATTLE) != 0;
    const bool itemWatch = shell.settings.itemPopups && (fieldBits & PK_NDS_FIELD_SCREEN) != 0 &&
                           (fieldBits & PK_NDS_FIELD_BATTLE) == 0;
    if ((shinyWatch && (tick % 6) == 0) || (battleWatch && (tick % 12) == 0) ||
        (itemWatch && (tick % 30) == 0) ||
        ((companionShown || quickShown || hudUp || webOn) && (tick % 12) == 0)) refresh();
    // LOW HP BEEP: a short beep while a battle runs and a party member is in the red.
    if (shell.settings.lowHpBeep && shell.settings.audioEffects && shell.hasSound && shell.soundFn &&
        shell.battle.valid && shell.battle.inBattle && (tick % 90) == 0) {
        bool low = false;
        for (const auto& mon : snapshot.party) if (mon.hp > 0 && mon.maxHp > 0 && mon.hp * 5 <= mon.maxHp) low = true;
        if (low) shell.soundFn(PD_SOUND_BEEP);
    }
    if (fieldGame && companionGame != DsGame::Unsupported) {
        uint32_t fought = 0;
        for (size_t i = 0; i < snapshot.party.size() && i < 6; ++i)
            if (snapshot.party[i].species > 0 && !snapshot.party[i].egg && snapshot.party[i].hp > 0) fought |= 1u << i;
        pk_ndsm_set_exp_share(shell.hasExpShare ? shell.expShare : 0, fought);
        // NO HMS NEEDED: the engine puts its hooks in or takes them out after each frame (pk_nds_call_hm_free_frame).
        pk_nds_set_hm_owned(hm_owned_mask(snapshot));
        pk_ndsm_set_hm_free(hmOn);
        // LEVEL CAP: the battle's EXP checks held at the next boss's top level while its code is loaded; 0 = the game's.
        shell.levelCapNow = capOn ? ds_level_cap(snapshot) : 0;
        pk_ndsm_set_level_cap(shell.levelCapNow);
        if (autoRead && (tick % 30) == 0) auto_refill();
    }
    if ((hudUp || webOn) && !snapshot.valid) refresh();
    if (!hudUp) {
        hudFocus = -1;
        hudHits.n = 0;
    }
}

bool overlay_compose(std::vector<uint32_t>& frame, int& w, int& h)
{
    pd_look_backdrop_use(lookEnv, &shell.settings); // MY LOOK's COMPANION BACKGROUND, while one is picked
    if (shell.settings.showPerf) perf_tick();
    if ((!companionShown || shell.second.on) && !quickShown) {
        // No overlay on the game screen: the HUD alone goes over the field, on the top screen's own pixels.
        draw_hud(frame, w, h);
        if (shell.settings.showPerf) draw_perf(frame, w, h);
        // SAVE STATE / LOAD STATE close the ring: their answer still goes over the game for a moment.
        if (noticeFrames) draw_notice(frame.data(), w, h);
        return false;
    }
    hudNativeOn = false; // the companion or the quick menu has the picture, not the HUD
    const int gameW = w, gameH = h;
    // The quick menu has the wider 4:3 it lays its ring out in. The wide picture is the window's shape at every ZOOM
    // step (the canvas grows, its aspect stays), so the overlay takes its width from it then; the stacked 256x384
    // screens aren't the window's shape and keep the layout's own width.
    if (companionShown && compW > 0) {
        // COMPANION VIEW > WINDOW on a host that shows the companion as a window over the game (overlay_companion_window):
        // the frame stays the game's, dimmed (the app's window dims it the same), and the companion is drawn into a
        // picture of its own for the host to put in the middle of the window.
        for (uint32_t& p : frame)
            p = 0xFF000000u | (((p >> 16 & 0xFF) * 115 / 255) << 16) | (((p >> 8 & 0xFF) * 115 / 255) << 8) | ((p & 0xFF) * 115 / 255);
        // The companion PD_COMPANION_PAD inside the window's picture, its backdrop running on under the padding.
        // VIEW MODERN / a smooth font: at the host's own pixels, its drawing on for this picture alone (PD_ENV_GET_LOOK).
        const bool lentWas = lookLent;
        compFine = pd_look_lend_fine(pd_look_lend_ask(lookEnv, compW, compH, &lookLent), &shell.settings);
        if (lookLent != lentWas) shell.build_order(); // VIEW and the smooth FONT TYPEs come with the host's drawing
        const int pad = PD_COMPANION_PAD, iw = compW - 2 * pad, ih = compH - 2 * pad, f2 = compFine * compFine;
        compPixels.assign((size_t) compW * compH * f2, 0xFF000000u);
        compInner.assign((size_t) iw * ih * f2, 0xFF000000u);
        pd_canvas cc, inner;
        pd_canvas_init_scaled(&cc, compW, compH, compPixels.data(), compFine);
        pd_canvas_init_scaled(&inner, iw, ih, compInner.data(), compFine);
        if (compFine > 1) pd_modern_suspend(false);
        shell.backdropFrame = &cc;
        shell.backdropX = shell.backdropY = pad;
        shell.draw(&inner, snapshot, companionGame != DsGame::Unsupported, map, icons);
        shell.backdropFrame = nullptr;
        pd_canvas_copy(&cc, pad, pad, &inner, 0, 0, iw, ih);
        pd_window_edge(&cc, pd_cur->title, pd_cur->titleCount, 4); // the app's WindowFrame
        if (compFine > 1) {
            pd_modern_suspend(true);
            pd_look_apply(nullptr, nullptr);
        }
        return true;
    }
    const bool windowShaped = (long long) gameW * 10 >= (long long) gameH * 15;
    // The companion's own canvas, as the Linux DS core's: the largest whole scale of 320x240 that still fits the
    // frontend's window (426x240 on 1280x720, 533x300 on 1600x900), so a font pixel stays 1/240-1/270 of the window's
    // height, as the GB / GBA core's companion. A frontend that doesn't name its window gets 341x256 (the Brick's
    // 1024x768 at 3x). SIDE PANEL keeps the game's canvas and fits the companion beside the game.
    int canvasW = 341, canvasH = 256;
    if (companionShown && shell.companionView == 0) {
        int winW = 0, winH = 0;
        overlay_window_size(winW, winH);
        if (winW > 0 && winH > 0) {
            const int s = std::max(1, std::min(winW / 320, winH / 240));
            canvasW = std::clamp(winW / s, 320, 640);
            canvasH = std::clamp(winH / s, 240, 480);
        }
    }
    int outW, outH;
    fillFine = 1;
    if (companionShown && shell.companionView == 0) {
        // The host's MODERN / smooth fonts at the window's own pixels, as the companion's window is drawn
        // (PD_ENV_GET_LOOK): the canvas fillFine pixels a unit and the picture that many times larger. Not while the
        // web page shows its own (it doesn't read this one).
        int winW = 0, winH = 0;
        overlay_window_size(winW, winH);
        if (lookEnv && winW > 0 && winH > 0) {
            const bool lentWas = lookLent;
            pd_look_lend_ask(lookEnv, canvasW, canvasH, &lookLent);
            if (lookLent != lentWas) shell.build_order();
            if (lookLent && pd_wants_fine_canvas(&shell.settings))
                fillFine = std::clamp(std::min(winW / canvasW, winH / canvasH), 1, 4);
        }
        // WINDOW: the companion is the whole picture, as the GB / GBA core's companion. The frontend scales it to the
        // window (an exact whole scale on a 1280x720 or 1920x1080 one), with no game around it to shrink it.
        outW = canvasW * fillFine;
        outH = canvasH * fillFine;
    } else {
        const int baseH = companionShown ? 256 : 384;
        const int baseW = windowShaped ? std::max(companionShown ? 341 : 512, (int) llround((double) baseH * gameW / gameH))
                                       : (companionShown ? 341 : 512);
        outW = baseW;
        outH = baseH;
    }
    std::vector<uint32_t> picture;
    picture.swap(frame);   // the game's frame (frame is empty now)

    frame.assign((size_t) outW * outH, 0xFF000000u);
    if (companionShown) {
        // COMPANION VIEW: WINDOW is the companion across the whole window (the picture is only the companion, as the GB /
        // GBA core's is); SIDE PANEL keeps the game on the left and docks the companion on the right.
        auto blit_fit = [](std::vector<uint32_t>& to, int tw, int th, int x0, int y0, int boxW, int boxH,
                           const std::vector<uint32_t>& from, int fw, int fh) {
            if (boxW <= 0 || boxH <= 0 || fw <= 0 || fh <= 0) return;
            const double s = std::min((double) boxW / fw, (double) boxH / fh);
            const int dw = std::max(1, (int) llround(fw * s)), dh = std::max(1, (int) llround(fh * s));
            const int dx = x0 + (boxW - dw) / 2, dy = y0 + (boxH - dh) / 2;
            for (int y = 0; y < dh; ++y) {
                const int dy2 = dy + y;
                if (dy2 < 0 || dy2 >= th) continue;
                const int sy = std::min(fh - 1, y * fh / dh);
                for (int x = 0; x < dw; ++x) {
                    const int dx2 = dx + x;
                    if (dx2 < 0 || dx2 >= tw) continue;
                    to[(size_t) dy2 * tw + dx2] = from[(size_t) sy * fw + std::min(fw - 1, x * fw / dw)];
                }
            }
        };
        static std::vector<uint32_t> companionCanvas;
        // LIGHT COMPANION: draw every other frame; the panel keeps the last picture between them.
        static unsigned lightDrawn;
        const size_t canvasPixels = (size_t) canvasW * canvasH * fillFine * fillFine;
        const bool lightSkip = shell.settings.lightCompanion && lightDrawn && tick - lightDrawn < 2 &&
                               companionCanvas.size() == canvasPixels;
        if (!lightSkip) {
            companionCanvas.assign(canvasPixels, 0xFF000000u);
            pd_canvas c;
            pd_canvas_init_scaled(&c, canvasW, canvasH, companionCanvas.data(), fillFine);
            if (fillFine > 1) pd_modern_suspend(false);
            shell.draw(&c, snapshot, companionGame != DsGame::Unsupported, map, icons);
            if (fillFine > 1) {
                pd_modern_suspend(true);
                pd_look_apply(nullptr, nullptr);
            }
            lightDrawn = tick;
        }
        if (shell.companionView != 0) {
            cover(picture, gameW, gameH, frame, outW, outH);
            const int panelW = std::clamp(outW * 42 / 100, 160, std::max(160, outW - 120));
            const int px = outW - panelW;
            for (int y = 0; y < outH; ++y)
                for (int x = px; x < outW; ++x) frame[(size_t) y * outW + x] = 0xFF15181Eu;
            for (int x = px; x < outW; ++x) {
                frame[x] = 0xFFF8F8F8u;
                frame[(size_t) (outH - 1) * outW + x] = 0xFFF8F8F8u;
            }
            for (int y = 0; y < outH; ++y) frame[(size_t) y * outW + px] = 0xFFF8F8F8u;
            blit_fit(frame, outW, outH, px + 6, 6, panelW - 12, outH - 12, companionCanvas, canvasW, canvasH);
        } else {
            // The companion's canvas is the picture: no frame around it and no scaling here (the frontend's is the exact
            // whole one), so every row and hit box sits where the shell drew it.
            std::copy(companionCanvas.begin(), companionCanvas.end(), frame.begin());
        }
        w = outW;
        h = outH;
        return true;
    }
    cover(picture, gameW, gameH, frame, outW, outH);
    menu.assign((size_t) outW * outH, QUICK_CLEAR);
    pd_canvas c;
    pd_canvas_init(&c, outW, outH, menu.data());
    pd_game presentation {};
    quick_item items[10] {};
    const int count = quick_items(items);
    quick_set_grid(shell.settings.quickGrid != 0);
    bool drawn = false;
    if (repelPicker) {
        const char* labels[3] = {repelLabels[0].c_str(), repelLabels[1].c_str(), repelLabels[2].c_str()};
        quick_list_draw(&c, "REPEL", labels, repelCount, repelSelected, shell.settings.hudLook);
        drawn = true;
    } else if (flyPicker) {
        std::vector<const char*> labels;
        for (const auto& destination : flyDestinations) labels.push_back(destination.name);
        quick_list_draw(&c, "FLY TO", labels.data(), int(labels.size()), flySelected, shell.settings.hudLook);
        drawn = true;
    } else if (count > 0) {
        quickSelected = std::clamp(quickSelected, 0, count - 1);
        drawn = quick_draw(&c, &presentation, items, count, quickSelected, shell.settings.hudLook);
    }
    if (drawn) {
        quick_finish(&c);
        quickW = outW;
        quickH = outH;
        for (size_t i = 0; i < menu.size(); ++i) {
            const uint32_t p = menu[i];
            if (p == QUICK_CLEAR) continue;
            const unsigned a = p >> 24;
            uint32_t& old = frame[i];
            if (a >= 255) old = p;
            else {
                const unsigned inv = 255 - a;
                old = 0xFF000000u | (((((p >> 16) & 0xFFu) * a + ((old >> 16) & 0xFFu) * inv) / 255) << 16)
                                   | (((((p >> 8) & 0xFFu) * a + ((old >> 8) & 0xFFu) * inv) / 255) << 8)
                                   | ((((p & 0xFFu) * a + (old & 0xFFu) * inv) / 255));
            }
        }
    }
    if (noticeFrames) draw_notice(frame.data(), outW, outH);
    w = outW;
    h = outH;
    return true;
}

unsigned overlay_keys(unsigned pressed, unsigned heldKeys)
{
    // L3 (the desktop's QUICK MENU button): a press opens the ring, another closes it. L2 keeps its tap for the
    // companion and hold for the quick menu.
    // R3 (the web page's ZOOM button, and a controller's stick click): the next EXPAND step. A core without ZOOM
    // steps ignores it.
    if (hit(pressed, RETRO_DEVICE_ID_JOYPAD_R3)) {
        // In a battle BATTLE ZOOM works in, its next step; the field's ZOOM keeps its own.
        if ((frameFieldBits & PK_NDS_FIELD_BATTLE) && shell.battle_zoom_next())
            say((std::string(pd_tr("BATTLE ZOOM")) + ": " + pd_tr(shell.row_value(DsCompanionUi::BattleZoom).c_str())).c_str());
        else
            shell.zoom_next();
        return 1u << RETRO_DEVICE_ID_JOYPAD_R3;
    }
    if (hit(pressed, RETRO_DEVICE_ID_JOYPAD_L3)) {
        if (quickShown) {
            quickShown = false;
            flyPicker = repelPicker = false;
            holdFrames = 0;
            return kAll;
        }
        if (!companionShown) {
            hudFocus = -1;
            quickShown = true;
            quickSelected = 0;
            holdFrames = 0;
            flyPicker = repelPicker = false;
            flyWhy = nullptr; // FLY asks again each time the menu opens (else one refusal dimmed it for good)
            refresh();
            return kAll;
        }
    }
    // The companion button the settings name (L2 to start with): a tap opens the companion, held for a moment the quick
    // menu. R2 stays the screen switch, as the host's keys are told.
    // The HUD cursor (hud.h's targets): its button puts the cursor on the first one, the arrows move it, A opens that
    // party slot / the map / the bag / the PC / the companion and B puts it away. While it is up the game gets nothing.
    const int hudButton = shell.hud_id();
    if (hudFocus >= 0) {
        if (hit(pressed, RETRO_DEVICE_ID_JOYPAD_B) || hit(pressed, RETRO_DEVICE_ID_JOYPAD_A) ||
            (hudButton >= 0 && hit(pressed, (unsigned) hudButton))) {
            const int target = hudFocus;
            hudFocus = -1;
            if (hit(pressed, RETRO_DEVICE_ID_JOYPAD_A) && !hit(pressed, RETRO_DEVICE_ID_JOYPAD_B)) hud_open_target(target);
        } else {
            const int dx = (int) hit(pressed, RETRO_DEVICE_ID_JOYPAD_RIGHT) - (int) hit(pressed, RETRO_DEVICE_ID_JOYPAD_LEFT);
            const int dy = (int) hit(pressed, RETRO_DEVICE_ID_JOYPAD_DOWN) - (int) hit(pressed, RETRO_DEVICE_ID_JOYPAD_UP);
            if (dx || dy) hudFocus = hud_step(&hudHits, hudFocus, dx, dy);
        }
        return kAll;
    }
    if (!companionShown && !quickShown && hudButton >= 0 && hudHits.n > 0 && field_free() &&
        hit(pressed, (unsigned) hudButton)) {
        hudFocus = hud_first(&hudHits);
        return kAll;
    }
    const unsigned companion = 1u << shell.companion_id();
    const bool l2 = (heldKeys & companion) != 0;
    if (!companionShown && !quickShown) {
        if (l2) {
            // Held for a moment: the quick menu. A tap (released before) opens the companion.
            if (++holdFrames >= 24) {
                quickShown = true;
                quickSelected = 0;
                holdFrames = 0;
                flyPicker = repelPicker = false;
                flyWhy = nullptr;
                refresh();
                return kAll;
            }
        } else {
            if (holdFrames > 0) show_companion();
            holdFrames = 0;
        }
        return 0;
    }
    if (quickShown) {
        if (hit(pressed, RETRO_DEVICE_ID_JOYPAD_B) || (pressed & companion)) {
            if (repelPicker || flyPicker) {
                repelPicker = flyPicker = false;
                return kAll;
            }
            quickShown = false;
            holdFrames = l2 ? 1 : 0;
            return kAll;
        }
        const int dx = (int) hit(pressed, RETRO_DEVICE_ID_JOYPAD_RIGHT) - (int) hit(pressed, RETRO_DEVICE_ID_JOYPAD_LEFT);
        const int dy = (int) hit(pressed, RETRO_DEVICE_ID_JOYPAD_DOWN) - (int) hit(pressed, RETRO_DEVICE_ID_JOYPAD_UP);
        if (repelPicker) {
            repelSelected = std::clamp(repelSelected + dy, 0, std::max(0, repelCount - 1));
            if (hit(pressed, RETRO_DEVICE_ID_JOYPAD_A)) {
                use_repel();
                repelPicker = quickShown = false;
            }
            return kAll;
        }
        if (flyPicker) {
            flySelected = std::clamp(flySelected + dy, 0, std::max(0, int(flyDestinations.size()) - 1));
            if (hit(pressed, RETRO_DEVICE_ID_JOYPAD_A)) confirm_fly();
            return kAll;
        }
        quick_item items[10] {};
        const int count = quick_items(items);
        if (count <= 0) return kAll;
        quickSelected = std::clamp(quickSelected, 0, count - 1);
        if (dx || dy)
            quickSelected = quick_step(count, quickSelected, dx, dy, quickW ? quickW : 512, quickH ? quickH : 384);
        if (hit(pressed, RETRO_DEVICE_ID_JOYPAD_A)) quick_activate();
        return kAll;
    }
    if (pressed & companion) {
        companionShown = false;
        holdFrames = l2 ? 1 : 0;
        return kAll;
    }
    if (shell.control(pressed)) {
        companionShown = false;
        return kAll;
    }
    return kAll;
}

unsigned overlay_strip_frame(int fieldBits, unsigned pressed, unsigned held, bool peek,
                             const uint32_t* bottomXrgb)
{
    stripHeld &= held;
    // A pick from the companion's BATTLE tab: its window goes, and the game's own buttons are pressed under it. The
    // player's keys stay out until it's played.
    tapsWere = battleControl.busy();
    if (tapsWere) {
        if (companionShown) companionShown = false;
        stripHeld |= held & kStripKeys;
        pickTap = battleControl.tick();
        stripInject = false;
        return kAll;
    }
    battleControl.tick();
    if (!strip_wanted(peek)) {
        strip = {};
        stripTap = {};
        stripInject = stripActive = false;
        stripHold = 0;
        stripView = {};
        return 0;
    }
    const bool inBattle = (fieldBits & PK_NDS_FIELD_BATTLE) != 0;
    if (!inBattle) strip.battle_over();
    const DsBattleView view = ds_read_battle(fieldGame, read_word, fieldBits);
    if (view.panel != DsBattlePanel::Native) stripHeld |= held & kStripKeys;
    if (stripGrace > 0) {
        --stripGrace;
        pressed = 0;
    }
    strip.select(view, (int) hit(pressed, RETRO_DEVICE_ID_JOYPAD_RIGHT) - (int) hit(pressed, RETRO_DEVICE_ID_JOYPAD_LEFT),
                 (int) hit(pressed, RETRO_DEVICE_ID_JOYPAD_DOWN) - (int) hit(pressed, RETRO_DEVICE_ID_JOYPAD_UP),
                 hit(pressed, RETRO_DEVICE_ID_JOYPAD_A), hit(pressed, RETRO_DEVICE_ID_JOYPAD_B));
    stripInject = strip.tapFrames > 0;
    stripTap = strip.tick();
    const bool wasUp = stripActive;
    stripActive = view.panel != DsBattlePanel::Native;
    if (stripActive) {
        const bool changed = stripView.panel != view.panel || stripView.personality != view.personality ||
                             stripView.partySlot != view.partySlot || stripView.species != view.species ||
                             (view.panel == DsBattlePanel::Moves && (stripView.moves != view.moves || stripView.pp != view.pp));
        if (changed) stripArtValid = false;
        // The ball rows change with the turn: read them when the panel changes and when the strip comes back.
        if (changed || !wasUp) {
            stripBalls = view;
            if (view.panel == DsBattlePanel::Actions && companionGame != DsGame::Unsupported && ram)
                ds_read_battle_balls(fieldGame, read_word, ram, ramSize, ds_read_companion(ram, ramSize, companionGame),
                                     stripBalls);
        }
        if (supported && !stripArtValid && bottomXrgb) {
            const bool ready = view.panel == DsBattlePanel::Actions ? ds_platinum_has_command_art(bottomXrgb)
                                                                     : ds_platinum_has_move_art(bottomXrgb, view);
            if (ready) {
                stripArt.assign(bottomXrgb, bottomXrgb + PK_NDS_W * PK_NDS_H);
                stripArtValid = true;
            }
        }
        if (stripView.personality != view.personality || stripView.partySlot != view.partySlot ||
            stripView.species != view.species || stripName.empty()) {
            stripName = ds_battle_species(view);
            if (companionGame != DsGame::Unsupported && ram) {
                // The prompt names the Pokemon by its nickname, as the game does: Gen 4 by personality, Gen 5 by its
                // party slot, the species checked either way.
                const auto party = ds_read_companion(ram, ramSize, companionGame).party;
                auto mon = party.end();
                if (view.gen5) {
                    if (view.partySlot >= 0 && (size_t) view.partySlot < party.size()) mon = party.begin() + view.partySlot;
                } else {
                    mon = std::find_if(party.begin(), party.end(),
                                       [&](const DsMon& c) { return c.personality == view.personality; });
                }
                if (mon != party.end() && ds_base_species(mon->species, companionGame) == view.species &&
                    !mon->nickname.empty()) stripName = mon->nickname;
            }
        }
        stripView = view;
        stripView.balls = stripBalls.balls;
        stripView.partyBalls = stripBalls.partyBalls;
        stripView.foeBalls = stripBalls.foeBalls;
        stripHold = 18;
    } else if (!inBattle || ((fieldBits & PK_NDS_FIELD_TOUCH_BATTLE_MENU) && !(strip.moveCommitFrames > 0 && strip.cancelingMove))) {
        stripHold = 0;
        stripView = {};
        stripArtValid = false;
    } else if (stripHold > 0 && !(fieldBits & PK_NDS_FIELD_TOUCH_FADES)) {
        --stripHold;
    }
    stripWasInBattle = inBattle;
    return stripHeld;
}

bool overlay_strip_active()
{
    return stripActive;
}

bool overlay_strip_tap(bool& down, int& x, int& y)
{
    if (tapsWere) {
        down = pickTap.down;
        x = pickTap.x;
        y = pickTap.y;
        return true;
    }
    if (!stripInject) return false;
    down = stripTap.down;
    x = stripTap.x;
    y = stripTap.y;
    return true;
}

int overlay_strip_draw(std::vector<uint32_t>& stage, const uint32_t* topXrgb)
{
    // The bag or the party is up: the strip, held while the screen fades to it, gives way (the host shows one of the two).
    if (!stripActive && overlay_touch_screen()) stripHold = 0;
    if (stripHold <= 0 || scene.dark || !battleStyle || !topXrgb) return -1;
    stage.resize(512 * 384);
    for (int y = 0; y < 384; ++y)
        for (int x = 0; x < 512; ++x) stage[(size_t) y * 512 + x] = topXrgb[(y / 2) * PK_NDS_W + x / 2] & 0xFFFFFFu;
    static std::vector<uint32_t> before;
    before = stage;
    const bool moves = stripView.panel == DsBattlePanel::Moves;
    // A tap in flight shows on the plate it lands on: B's is the move panel's back plate.
    const bool pressed = strip.tapFrames > 0;
    const int focus = !moves ? strip.actionFocus : pressed && strip.cancelingMove ? 4 : strip.moveFocus;
    ds_draw_battle_strip(stage.data(), *battleStyle, stripView, stripName, focus, stripActive && !pressed,
                         shell.settings.lightCompanion ? 0 : tick, stripArtValid ? stripArt.data() : nullptr, pressed);
    // The rows the strip drew on, from the first one it changed (a whole DS row: an even stage row).
    for (int y = 0; y < 384; ++y)
        if (std::memcmp(&stage[(size_t) y * 512], &before[(size_t) y * 512], 512 * sizeof(uint32_t)))
            return y & ~1;
    return -1;
}
