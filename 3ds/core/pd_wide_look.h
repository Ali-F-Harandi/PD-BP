// LOOK AROUND (the app's WideCamera.kt look-around, keep in step): the right stick (a New 3DS's C-stick) moves EXPAND's view.
// Standing, the view moves with the stick and stays where it's left; walking glides it back to the player, or with the
// stick held follows it, the player kept on screen; off the field it springs back.
#ifndef PD_WIDE_LOOK_H
#define PD_WIDE_LOOK_H

#include <stdbool.h>

struct pd_wide_look { float x, y; };

// One frame of [dt] seconds: [sx] / [sy] the stick, -1..1 (right / down positive); [w] x [h] the window in game pixels,
// [frameW] x [frameH] the game's own frame. The view's offset from the middle, in whole game pixels, into [dx] / [dy].
void pd_wide_look_step(struct pd_wide_look* l, float sx, float sy, bool walking, bool close, int w, int h, int frameW,
                       int frameH, float dt, int* dx, int* dy);

#endif
