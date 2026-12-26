/* save_writer.h: a thread for each write, joined when its result is taken, so none is left when the program ends (on the
 * Switch the Homebrew Menu unloads the program under it). */
#include "save_writer.h"

#include <SDL.h>
#include <string.h>

static struct {
  SDL_Thread *thread;
  SDL_atomic_t done;
  save_write_fn write;
  char path[8192];
  unsigned char *data;
  size_t size;
  bool ok;
} job;

static int run(void *unused) {
  (void)unused;
  job.ok = job.write(job.path, job.data, job.size, true);
  SDL_AtomicSet(&job.done, 1);
  return 0;
}

bool save_writer_start(save_write_fn write, const char *path, unsigned char *data, size_t size) {
  const size_t n = strlen(path);
  if (job.thread || n >= sizeof job.path)
    return false;
  memcpy(job.path, path, n + 1);
  job.write = write;
  job.data = data;
  job.size = size;
  job.ok = false;
  SDL_AtomicSet(&job.done, 0);
  job.thread = SDL_CreateThread(run, "pd-save", NULL);
  return job.thread != NULL;
}

bool save_writer_busy(void) { return job.thread != NULL; }

bool save_writer_take(bool wait, bool *ok, unsigned char **data, size_t *size) {
  if (!job.thread || (!wait && !SDL_AtomicGet(&job.done)))
    return false;
  SDL_WaitThread(job.thread, NULL);
  job.thread = NULL;
  *ok = job.ok;
  *data = job.data;
  *size = job.size;
  job.data = NULL;
  return true;
}
