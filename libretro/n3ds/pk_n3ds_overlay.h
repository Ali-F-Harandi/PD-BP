// GPL-3.0. The desktop 3DS core's companion, HUD, quick menu, battle buttons and screen layouts (pk_n3ds_overlay.cpp), apart
// from Azahar's headers: pk_n3ds_core.cpp feeds it the game's memory, the keys and the mouse, and does what it answers.
#pragma once
#include "../../linux/pd_env.h"
#include <cstddef>
#include <cstdint>
#include <functional>
#include <string>
#include <vector>

struct N3dsOverlayHost {
    std::function<bool(unsigned cmd, void* data)> environment;
    std::function<bool(uint32_t address, void* out, size_t n)> read; // the game process's memory, whole or not at all
    std::function<bool(uint32_t address, const void* data, size_t n)> write;
    std::function<bool(std::vector<uint8_t>&)> saveState; // BOSS RETRY's, in memory
    std::function<bool(const std::vector<uint8_t>&)> loadState;
    bool vulkan = false;
};

// What the player does this frame, as the frontend has it.
struct N3dsInput {
    unsigned keys = 0;          // RETRO_DEVICE_ID_JOYPAD_* bits
    int leftX = 0, leftY = 0;   // the circle pad, -0x7fff..0x7fff
    int rightX = 0, rightY = 0;
    int pointerX = 0, pointerY = 0; // in the canvas (screens.w x screens.h)
    bool pointerDown = false;
    int wheel = 0;              // notches, down positive
};
// What the game gets of it.
struct N3dsGameInput {
    unsigned keys = 0;
    int leftX = 0, leftY = 0, rightX = 0, rightY = 0;
    bool touch = false;
    int touchX = 0, touchY = 0; // the touch screen's 320 x 240
};

void n3ds_overlay_load(const char* cartPath, const char* saveDir, N3dsOverlayHost host);
void n3ds_overlay_close();
void n3ds_overlay_window(int w, int h);      // the window's size, when it changes
void n3ds_overlay_dual();                    // each frame first: the host's second screen
int n3ds_overlay_resolution();               // 3DS RESOLUTION: how many times the console's
N3dsGameInput n3ds_overlay_input(const N3dsInput& in);
void n3ds_overlay_frame();                   // after the game's frame: reads, then what to draw
void n3ds_overlay_view(float& widen, float& zoom); // EXPAND and BATTLE ZOOM for the next frame
bool n3ds_overlay_screens(pd_screens& out);  // false = this frontend lays the frame out itself
bool n3ds_overlay_ff_silent();               // FF AUDIO off
void n3ds_overlay_before_state();            // the camera put back before a state is taken
bool n3ds_overlay_load_held();               // SHINY HUNT keeps a shiny: no state load now
void n3ds_overlay_loaded();                  // a state was loaded, or the game restarted
