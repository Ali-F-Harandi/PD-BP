/* save_writer.c with a card that is slow, or refuses: the caller never waits unless it asks to, the bytes written are the
 * ones handed over, and a write that failed says so. */
#include "save_writer.h"

#include <SDL.h>
#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

enum { SIZE = 512 * 1024, SLOW_MS = 300 };
static unsigned char card[SIZE];
static char written[64];
static bool refuse;
static SDL_atomic_t writes;

static bool slow_card(const char *path, const void *data, size_t size, bool sync) {
  assert(size == SIZE && sync);
  SDL_Delay(SLOW_MS);
  SDL_AtomicAdd(&writes, 1);
  if (refuse)
    return false;
  snprintf(written, sizeof written, "%s", path);
  memcpy(card, data, size);
  return true;
}
static unsigned char *image(unsigned char fill) {
  unsigned char *d = malloc(SIZE);
  assert(d);
  memset(d, fill, SIZE);
  return d;
}

int main(int argc, char **argv) {
  (void)argc, (void)argv;
  bool ok;
  unsigned char *data;
  size_t size;
  assert(!save_writer_busy() && !save_writer_take(true, &ok, &data, &size));

  // Handed over at once; the frames go on while the card is written.
  unsigned char *first = image(1);
  unsigned t0 = SDL_GetTicks();
  char path[32] = "game.sav";
  assert(save_writer_start(slow_card, path, first, SIZE));
  memset(path, 'x', sizeof path - 1); // the path is the writer's own copy
  assert(!save_writer_take(false, &ok, &data, &size));
  assert(SDL_GetTicks() - t0 < SLOW_MS / 2);

  // One at a time: the second stays the caller's, and doesn't touch the first.
  unsigned char *second = image(2);
  assert(save_writer_busy() && !save_writer_start(slow_card, "game.sav", second, SIZE));
  while (!save_writer_take(false, &ok, &data, &size))
    SDL_Delay(1);
  assert(ok && data == first && size == SIZE && !save_writer_busy());
  assert(!strcmp(written, "game.sav") && card[0] == 1 && card[SIZE - 1] == 1);
  free(data);

  // Waiting, as a game closes: the save is on the card when it returns, and the result comes once.
  assert(save_writer_start(slow_card, "game.sav", second, SIZE));
  assert(save_writer_take(true, &ok, &data, &size) && ok && data == second);
  assert(card[0] == 2 && card[SIZE - 1] == 2);
  assert(!save_writer_take(true, &ok, &data, &size));
  free(second);

  // A card that refuses: said so, what was there stays, and the next write goes.
  refuse = true;
  unsigned char *third = image(3);
  assert(save_writer_start(slow_card, "game.sav", third, SIZE));
  assert(save_writer_take(true, &ok, &data, &size) && !ok && data == third && card[0] == 2);
  refuse = false;
  assert(save_writer_start(slow_card, "game.sav", third, SIZE));
  assert(save_writer_take(true, &ok, &data, &size) && ok && card[0] == 3);

  // A path too long to keep isn't taken.
  static char longer[9000];
  memset(longer, 'a', sizeof longer - 1);
  assert(!save_writer_start(slow_card, longer, third, SIZE) && !save_writer_busy());
  free(third);
  assert(SDL_AtomicGet(&writes) == 4);
  puts("PASS the save on a thread of its own");
  return 0;
}
