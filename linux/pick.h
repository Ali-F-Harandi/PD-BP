/* The computer's own file and folder windows, for the game list's IMPORT SAVE, REPLACE COVER, TEXTURE PACK, PATCH A ROM and
 * its folders: macOS' open panel, Windows' file dialog, zenity (GNOME, SteamOS) or kdialog (KDE) on Linux. A handheld, the
 * Switch and Steam's Game Mode have none: pd_pick_available() is false there and the host's own browser (browse.h) is used, as it is for a
 * player on a controller, who can't use these windows. */
#ifndef PD_PICK_H
#define PD_PICK_H

#include <stdbool.h>

/* [windowed]: the host has a window manager to show such a window in. */
void pd_pick_init(bool windowed);
bool pd_pick_available(void);
/* The file [name] is one [kind] takes, by its ending (a folder's kind takes none). */
bool pd_pick_takes(int kind, const char *name);
/* [kind] is library.h's LIB_PICK_*, [start] a folder to open at (or NULL). The path picked, with / between its folders, in a
 * buffer the next call reuses; NULL = cancelled. [idle] runs while the window is up where this thread has to wait for it
 * (Linux: the desktop calls a program that stops answering frozen), NULL = none. */
const char *pd_pick(const char *title, int kind, const char *start, void (*idle)(void));

#endif
