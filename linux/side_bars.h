/* SIDE BARS' pictures (the app's MY LOOK LEFT BAR / RIGHT BAR, CustomLook.bars): bar-left.png and bar-right.png in the
 * companion's look/ folder, each cropped to fill the room beside a game that doesn't fill the screen (left and right of
 * it, or above and below when that's where the room is). One picture set: both sides show it. Shared by the cores. */
#ifndef POCKET_SIDE_BARS_H
#define POCKET_SIDE_BARS_H

#include <stdbool.h>
#include <stdint.h>

/* SIDE BARS' values (pd_settings.sideBars). */
enum { SIDE_BARS_DEFAULT, SIDE_BARS_BLACK, SIDE_BARS_PICTURES };

/* (Re)reads [dir]/look/bar-left.png and bar-right.png; true if either is there. */
bool side_bars_load(const char *dir);
bool side_bars_have(void);

/* The two rooms beside a gw x gh game at (gx, gy) in a cw x ch canvas: [rects] gets x, y, w, h of each (left / top
 * first); a room narrower than 2 pixels is 0 wide. */
void side_bars_rooms(int cw, int ch, int gx, int gy, int gw, int gh, int rects[2][4]);

/* Room [side]'s picture cropped to w x h, as 0x00RRGGBB (kept until the next call for another size), or NULL. */
const uint32_t *side_bars_picture(int side, int w, int h);

#endif
