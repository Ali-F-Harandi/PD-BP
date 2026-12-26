/* A keyboard on the screen, for every text box of the desktop hosts: a handheld or a controller on a TV has no other way to type
 * (Steam's own comes up in Game Mode, the Switch has the console's). The D-pad walks it and A presses, a tap or a click does
 * too, and it has a PASTE key. It only says what was pressed: whose box it is, is the caller's. */
#ifndef PD_OSK_H
#define PD_OSK_H

#include <stdbool.h>

#include "pd_canvas.h"

enum osk_out { OSK_NONE, OSK_TEXT, OSK_BACKSPACE, OSK_DONE, OSK_CANCEL, OSK_PASTE, OSK_NEWLINE, OSK_FIELD };
enum { OSK_LINES = 1, OSK_FIELDS = 2 }; /* a box of several lines has NEW LINE; L / R goes to the page's other box */

/* Up, on the letters; [flags] as above. */
void osk_open(unsigned flags);
void osk_close(void);
bool osk_up(void);
/* How many units of a canvas [w] x [h] it takes along the bottom (0 = it's down). */
int osk_height(int w, int h);
void osk_draw(struct pd_canvas *c);
/* library.h's LIB_* keys pressed; a tap at (x, y) of the canvas last drawn to ([on] = it was on the keyboard, a key or not).
 * [text]: what OSK_TEXT types. */
enum osk_out osk_keys(unsigned down, char text[8]);
enum osk_out osk_tap(int x, int y, bool *on, char text[8]);
/* The mouse over a key: the cursor goes there. */
bool osk_hover(int x, int y);

#endif
