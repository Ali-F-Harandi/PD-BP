/* The battery save written on a thread of its own while a game runs. Reaching the card takes the write, its flush and the
 * rename, 80 to 265 ms on a Switch's SD card, and on the main thread that was as many frames not drawn each time the
 * player saved.
 *
 * One write at a time. The writer keeps its own copy of the save, so the game can go on changing its memory; the caller
 * learns how the write went from save_writer_take, and only then counts the save as being on the card. */
#ifndef PD_SAVE_WRITER_H
#define PD_SAVE_WRITER_H

#include <stdbool.h>
#include <stddef.h>

typedef bool (*save_write_fn)(const char *path, const void *data, size_t size, bool sync);

/* Hands [data] (malloc'd) over to be written to [path]. False when it wasn't taken: a write is still going, the path is
 * too long or no thread could be made. Then [data] is still the caller's. */
bool save_writer_start(save_write_fn write, const char *path, unsigned char *data, size_t size);
/* A write is going, or its result hasn't been taken. */
bool save_writer_busy(void);
/* The result of a finished write, once: *ok, and the data handed back (the caller's to free). With [wait], a write still
 * going is waited for. False when there is nothing to take. */
bool save_writer_take(bool wait, bool *ok, unsigned char **data, size_t *size);

#endif
