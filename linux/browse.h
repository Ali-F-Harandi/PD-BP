/* The host's own file and folder browser, for everything a computer's file window can't do: a handheld, the Switch, Steam's
 * Game Mode, and a computer used from a controller. It's a list of rows in the KEYBOARD page's window (struct pd_menu); the
 * host runs it over the game list (main.c's browse_modal). */
#ifndef PD_BROWSE_H
#define PD_BROWSE_H

#include <stdbool.h>

#include "pd_menu.h"

/* The picker for [kind] (library.h's LIB_PICK_*) opened at the folder [start], or at [fallback] when that isn't there. */
void browse_open(const char *title, int kind, const char *start, const char *fallback);
struct pd_menu *browse_menu(void);
/* The selected row picked, and B (a folder up). 1 = browse_path() is the pick, -1 = closed without one, 0 = goes on. */
int browse_enter(void);
int browse_up(void);
const char *browse_path(void);

#endif
