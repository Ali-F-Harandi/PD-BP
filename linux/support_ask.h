/* The support window's play time and answers (pd_support.h) for the desktop and Switch host, in DATA/support.txt: a file of its
 * own, since a game started without the game list has no list to save. */
#ifndef POCKET_SUPPORT_ASK_H
#define POCKET_SUPPORT_ASK_H

#include <stdbool.h>

void support_open(const char *dataDir);
bool support_due(void);
void support_answer(int answer); /* PD_SUPPORT_LATER ... */
/* Once a frame of a game: [playing] = going forward (no menu over it). support_stop: the game closed. */
void support_tick(bool playing);
void support_stop(void);

#endif
