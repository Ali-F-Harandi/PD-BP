// The PokeDaisy overlay over the Windows DS core: the app's companion (PARTY / BAG / MAP / GUIDE / POKéDEX / SETTINGS)
// and the quick menu, drawn by the same portable presentation the Linux DS core and the 3DS port use
// (linux/libretro-ds/companion_ui.cpp, 3ds/core's pd_ui, linux/quick_menu.c). The game keeps running underneath, sound
// and all; the overlay takes the picture and the pad until it closes.
#pragma once

#include "pd_env.h"

#include <cstdint>
#include <vector>

// Once the ROM is loaded: reads it for the companion's ids and art, opens its settings beside the save, and takes the
// first snapshot. [saveDir] holds pokedaisy-ds/settings.ini, as the GB / GBA cores' pokedaisy/settings.ini does.
void overlay_load(const char* romPath, const char* saveDir);
// The host's RetroAchievements snapshot (PD_ENV_GET_ACHIEVEMENTS): the companion's ACHIEVEMENTS tab. NULL before a game or
// when the host wasn't built with it; the core owns the storage and keeps it for the loaded game's lifetime.
void overlay_set_achievements(const struct pd_achievements* achievements);
// A core reset or a state load: closed, with the next open reading the save again.
void overlay_reset();
// Once a frame, before composing: a snapshot every twelve frames while the overlay shows.
void overlay_tick(int fieldBits);
// The companion has the picture (the quick menu keeps the game's). The core skips the touch screen and R2 then.
bool overlay_open();
bool overlay_two_screen_app();
bool overlay_touch_beside();
// The companion or the quick menu has the picture: the host's native touch panel must not be drawn over either.
bool overlay_menu_open();
// A tap a menu or the HUD took is still down: the game's touch screen may be under it now, and never gets it.
bool overlay_tap_held();
// The game wants its touch screen over the wide picture: the app's ONE SCREEN floating window. The core draws the bottom
// screen in a panel over the top one while this is true, including a battle's command, move, bag and party screens.
bool overlay_touch_screen();
// This frame's field read says a battle runs: the core lets EXPAND carry the battle into the wide margins.
bool overlay_battle();
// BATTLE BUTTONS (the DSperate core's strip, linux/libretro-ds/battle_strip.h): once a frame after overlay_keys, the battle
// read, the strip's D-pad / A / B ([pressed] / [held], libretro ids) and Platinum's art off [bottomXrgb] (the touch screen,
// XRGB, may be null). [peek]: the touch screen is on show by hand (R2, the stylus cursor), so no strip. Returns the keys the
// game must not see. While overlay_strip_active the battle's command and move screens don't float in.
unsigned overlay_strip_frame(int fieldBits, unsigned pressed, unsigned held, bool peek, const uint32_t* bottomXrgb);
bool overlay_strip_active();
// The strip's tap on the game's touch screen this frame (DS pixels), false when it has none.
bool overlay_strip_tap(bool& down, int& x, int& y);
// The strip over [topXrgb] (the 256x192 top screen) at twice its size in [stage] (512x384), and the first stage row it
// drew on (even); -1 when no strip shows this frame.
int overlay_strip_draw(std::vector<uint32_t>& stage, const uint32_t* topXrgb);
// The companion's SCREENS rows: SINGLE SCREEN (one screen only), SWAP SCREENS (top and touch trade places), DS TOUCH
// SCREEN (the peeked touch screen fills the picture) and OVERLAY (0 none, 1 DAISY, 2 PIXEL).
bool overlay_single_screen();
bool overlay_swap_screens();
bool overlay_touch_stretch();
int overlay_style();
int overlay_side_bars(); // SIDE BARS: the companion's row (0 DEFAULT, 1 BLACK, 2 MY PICTURES)
// SHINY HUNT: a load or restart waits while a shiny is out ([held]); after one, a RESETS try is counted ([loaded]). [close]
// writes the hunts and lets go of the game's names and icons (unload).
bool overlay_hunt_load_held();
void overlay_hunt_loaded();
void overlay_hunt_close();
void overlay_areas_close(); // the cart's file, held for its AREA maps
// The companion's ASPECT / ZOOM (its SETTINGS, the app's SCREEN group): the core lays the wide picture out for them.
// ZOOM is the app's list step, 0 = 1x (EXPAND as it was).
bool overlay_wide();
// LOOK AROUND: the wide picture's window follows the right stick (or a right-button drag).
bool overlay_look_around();
// COMPANION VIEW: 0 WINDOW (the companion filling the window, as the GB / GBA core's does), 1 SIDE PANEL (beside the
// game).
int overlay_companion_view();
// DS RESOLUTION: 0 ORIGINAL, 1-7 = the 3D at 2x-8x on the GPU renderer.
int overlay_ds_resolution();
// SHADERS: the values the host draws the game's picture through, and whether it draws them now (the companion is shown
// and ON COMPANION is off). False when this core has no SHADERS page.
bool overlay_shader_message(struct pd_shaders* msg);
// The companion's DS LAYOUT (Settings, the app's DsLayout): ONE SCREEN, TOP, BOTTOM, SIDE BY SIDE, STACKED,
// LARGE + SMALL or PICTURE IN PICTURE. The Windows core lays the game out for it, as the Linux core does.
int overlay_ds_layout();
int overlay_zoom();
// SETTINGS > AUTO ZOOM IN: whether a text box on the field steps the ZOOM in to 1x (the app's rule).
bool overlay_auto_zoom();
// The frontend's window (pokedaisy_window, else its PANEL preset): the companion's canvas is laid out from it, the largest
// whole scale of 320x240 that fits, so its text keeps the window's size across resolutions.
void overlay_window_size(int& w, int& h);
// Where this frame puts the game's top screen in the picture: the HUD (when the settings have it on) is drawn there, at
// the screen's own 256x192, over the field and under any overlay. Called once a frame, before overlay_compose.
void overlay_view(int topX, int topY, bool topShown);
// The HUD's 256x192 picture's box in the picture (the 1x top screen, scaled with the window): compose_layout.
void overlay_hud_box(int x, int y, int w, int h);
// A host that draws the HUD itself (PD_ENV_SET_HUD): draw_hud keeps it out of the frame then, and overlay_hud_native hands
// it the picture at its own resolution, so a ZOOM step's canvas scaling never resamples it.
// [environment]: the core's, asked for the HUD's room in the window (PD_ENV_GET_HUD_ROOM): a host that knows it gets the HUD
// drawn at the window's own pixels with the app's full-size parts (overlay_hud_windowed), not the 256x192 picture.
void overlay_hud_host(bool host, bool (*environment)(unsigned, void*));
bool overlay_hud_windowed(void);
// How much of the height the HUD's bottom right corner takes: PICTURE IN PICTURE's touch screen sits above it.
double overlay_hud_clear(void);
// The companion as a window over the running game (PD_ENV_SET_COMPANION): [host] the frontend shows one; [panelW] x
// [panelH] its window. Set before overlay_compose each frame; the window is used where pd_companion_size gives one.
void overlay_companion_window(bool host, int panelW, int panelH);
// The frontend's environment, for PD_ENV_GET_LOOK: the window drawn with its MODERN look at its own pixels (pd_look_lend.h).
// nullptr when the core goes.
void overlay_companion_look(bool (*env)(unsigned, void*));
// After overlay_compose: the window's picture for the host (active 0 = none), then the host's answer (the mouse over it).
void overlay_companion_native(struct pd_companion* msg);
void overlay_companion_reply(const struct pd_companion& reply);
// The frontend's own settings in the companion's SETTINGS (PD_ENV_FRONT_ROWS): the row pressed for it (-1 none), then
// its answer (the rows, and its menu's SETTINGS opening the companion there).
int overlay_front_press();
void overlay_front_rows(const struct pd_front_rows& rows);
// This frame's HUD for that host: its 256x192 picture (SMALL and NORMAL at half, in the box's corners) and the box. False
// when no HUD is on the picture, and the core withdraws it.
bool overlay_hud_native(struct pd_hud* msg);
// The host's web companion is on: the companion is drawn into the page's own 341 x 256 panel every frame, and a tap
// over it works that companion without opening it on the PC or reaching the game's touch screen. [on] is set once a
// frame from PD_ENV_WEB_COMPANION; overlay_tick then keeps its snapshot as fresh as the PC companion's.
void overlay_web(bool on);
// The companion for the page, whether or not the PC shows it: [pixels] is filled at 341 x 256 and [w] / [h] set. The
// caller sends it with PD_ENV_SET_COMPANION_PANEL. False when this backend has no companion to draw.
bool overlay_web_panel(std::vector<uint32_t>& pixels, int& w, int& h);
// A tap from the page in that 341 x 256 panel: the companion's own touch, never the game's.
void overlay_web_touch(int x, int y, bool down);
// Dual-screen Linux / desktop host (PD_ENV_DUAL_SCREEN / PD_ENV_SET_SECOND_SCREEN):
void overlay_second_ask(int& single, int& swap); // what SINGLE SCREEN / SWAP SCREENS were set to (-1 nothing)
void overlay_second(bool has, bool on, bool single, bool swap); // the host's answer
bool overlay_dual_panel(std::vector<uint32_t>& pixels, int w, int h);
void overlay_close_companion();
// A pointer press on the picture (the overlay's own size while it shows, canvas pixels): true when the companion, the
// HUD or the quick menu takes it, so the game's touch screen doesn't. A click on a HUD part runs it; on a quick menu
// tile, runs the tile; on the companion, its tab, row, button or gear. [hudX], [hudY]: the same press on the HUD as the
// host places it (PD_ENV_GET_HUD_POINTER): canvas pixels, or 0..0xFFFE over the HUD itself when it's overlay_hud_windowed.
bool overlay_pointer(int x, int y, bool down, int hudX, int hudY);
// The wheel, in notches (>0 down): the companion's open list moves as UP / DOWN would. True when the overlay took it.
bool overlay_wheel(int notches, bool second = false); // [second]: over the companion on the second screen
// When the overlay shows, [frame] (the game's composed picture, [w] x [h]) becomes the overlay's at twice the size, and
// [w] / [h] its own. False leaves the frame alone.
bool overlay_compose(std::vector<uint32_t>& frame, int& w, int& h);
// This frame's keys, in libretro ids: L3 toggles the quick menu; L2 opens the companion (a tap toggles it), held for a
// moment it opens the quick menu too. Returns the keys the game must not see (all of them while the overlay is open).
unsigned overlay_keys(unsigned pressed, unsigned held);
// The quick menu's SAVE STATE / LOAD STATE: the frontend's state slot for this ROM (states/<ROM>.ss), so the ring and the
// host's hotkey share one file. Load closes the overlay and puts the state back.
bool overlay_state_exists();
bool overlay_state_save();
bool overlay_state_load();
// The quick menu's FF tile: the host owns the speed, so ask it to toggle. False when the frontend doesn't know the command.
bool overlay_fast_forward();
bool overlay_set_fast_forward(bool on);
// The running game's status-bar facts (PD_ENV_SET_STATUS_BAR): place and money from the companion snapshot, refreshed a
// few times a second while the game shows. [msg] is filled and true returned; the DS core sends it to the host.
bool overlay_status(struct pd_status_bar* msg);
// FF AUDIO: the game's sound under fast-forward. False silences the audio batch while the host fast-forwards.
// FF MUSIC: whether the game's own sound is heard sped up under fast-forward, and STEADY (the song at its real speed
// from a copy of the game's sound side, pk_nds_music.h; offered where the host plays real-speed sound under FF).
bool overlay_ff_audio();
bool overlay_ff_steady();
void overlay_ff_steady_host(bool host);
// The companion / screen buttons the settings name, in libretro ids: the game never sees them, and the screen one toggles
// the bottom screen alone (screen_id is -1 for NONE).
unsigned overlay_companion_button();
int overlay_screen_button();
// AUTO-RUN: B held for the player this frame, from the settings and the field read.
bool overlay_auto_run(unsigned padMask);
