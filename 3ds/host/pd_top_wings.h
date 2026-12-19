// HUD > LAYOUT's WINGS on the 3DS's top screen (core/pd_wings.h draws them): the game pixel for pixel in the middle, the
// team, the area and the battle round it. Each wing and bar is kept as drawn and drawn again only when what it shows has
// changed, one a frame, so an Old 3DS never draws them all in the frame of a hit.
#ifndef PD_TOP_WINGS_H
#define PD_TOP_WINGS_H

#include <stdbool.h>
#include <stdint.h>

#include "../core/pd_wings.h"

struct pd_top_wings {
    struct pd_wings_layout layout;
    bool fits;        // the layout holds for this game's picture
    uint32_t* px;     // the four pictures, one after the other; NULL until WINGS is first on
    uint32_t key[4];  // what each shows
    bool drawn;       // all four are there
    unsigned serial;  // goes up with every picture drawn
    unsigned tick;
};

// A game's start (its picture's size) and its end.
void pd_top_wings_start(struct pd_top_wings* w, int gameW, int gameH);
void pd_top_wings_end(struct pd_top_wings* w);
// The theme, dark mode or the language changed: all of them again.
void pd_top_wings_stale(struct pd_top_wings* w);
// Once a frame while WINGS is on, before pd_top_wings_put. The app's font must be set. False = no memory for them.
bool pd_top_wings_tick(struct pd_top_wings* w, const struct pd_game* g, const struct pd_snapshot* s, const struct pd_wings_info* info);
// Into the 400 x 240 overlay. [behind] what's drawn there already (the QUICK MENU): dimmed, only over [clear] pixels.
void pd_top_wings_put(const struct pd_top_wings* w, uint32_t* overlay, uint32_t clear, bool behind);

#endif
