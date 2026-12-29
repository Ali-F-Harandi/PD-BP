/* A game file opened from outside PokeDaisy: Finder, Explorer or a Linux file manager (main.c's --open and SDL's dropped
 * files). A second start on the same DATA folder hands its file to the PokeDaisy that's open and ends: two at once could
 * both have the game open, and the last one closed would write its save over the other's. */
#ifndef PD_OPEN_FILE_H
#define PD_OPEN_FILE_H

#include <stdbool.h>
#include <stddef.h>

#if defined(PD_SWITCH) || defined(PD_UWP) // nothing opens a file there
static inline bool pd_open_start(const char *data, const char *file) { return (void)data, (void)file, false; }
static inline bool pd_open_take(char *out, size_t size) { return (void)out, (void)size, false; }
#else
/* This start's claim on [data]. True: another PokeDaisy has it and [file] was handed over, so this one ends. [file] NULL:
 * a plain start, which never ends here. Where the folder can't be locked (some memory cards), every start goes on alone. */
bool pd_open_start(const char *data, const char *file);
/* A file another start handed over since the last call: its whole path into [out]. Cheap enough for every frame. */
bool pd_open_take(char *out, size_t size);
#endif

#endif
