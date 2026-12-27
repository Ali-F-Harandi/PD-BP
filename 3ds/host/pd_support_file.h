// The support window (pd_support.h) on the consoles: its play time and answers in a small file of the app's folder, and the
// window over the game list's finished picture. Shared by the 3DS and the Vita, which have no browser: a site is its code.
#pragma once

#include <stdbool.h>
#include <stdint.h>

struct pd_canvas;

// As the app starts, before the list opens: [path] is kept (a string that stays).
void pd_support_file_open(const char* path);
// Each time round a game's loop, [now] in ms. The file is written on pd_writer's thread, never in the game's way.
void pd_support_file_play(int64_t now);
void pd_support_file_stop(void); // the game closed

// The list is up with nothing over it: opens the window if it's due. True when it just did (the list is drawn again).
bool pd_support_list_due(void);
bool pd_support_list_open(void);
// The D-pad (dx, dy), A, B and a touch as it lands, while it's open. True when the picture changed.
bool pd_support_list_keys(int dx, int dy, bool a, bool b);
bool pd_support_list_touch(int x, int y);
void pd_support_list_draw(struct pd_canvas* c);
