/* The pieces of the windows that ask something over a game list (pd_support_draw.c, pd_update_draw.c): one frame, one kind of
 * button. A rectangle is x, y, w, h. */
#ifndef PD_ASK_H
#define PD_ASK_H

#include "pd_canvas.h"

void pd_ask_place(int r[4], int x, int y, int w, int h);
bool pd_ask_inside(const int r[4], int x, int y);
/* A window in the middle of [c], its rectangle in [r], with its title; the room inside starts at the y it gives back. */
int pd_ask_frame(struct pd_canvas* c, int r[4], int width, int height, const char* title);
void pd_ask_face(struct pd_canvas* c, const int r[4], bool on);
void pd_ask_button(struct pd_canvas* c, const int r[4], const char* text, bool on);

#endif
