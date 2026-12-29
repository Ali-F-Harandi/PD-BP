// open_file.h's hand-over: DATA/pokedaisy.lock says who's open, DATA/open-game.txt is the file for them.
#include "open_file.h"

#include <errno.h>
#include <fcntl.h>
#include <limits.h>
#include <stdio.h>
#include <string.h>
#include <time.h>
#include <unistd.h>
#ifdef _WIN32
#include <windows.h>
#else
#include <sys/file.h>
#endif

#ifndef PATH_MAX
#define PATH_MAX 4096
#endif

static char lockPath[PATH_MAX + 32], askPath[PATH_MAX + 32];
static bool mine, someone; // the lock is ours; another PokeDaisy had it when we looked

/* The system lets go of it when the program ends, a crash too. */
static bool claim(void) {
  someone = false;
  if (mine || !lockPath[0])
    return mine;
#ifdef _WIN32
  HANDLE h = CreateFileA(lockPath, GENERIC_READ | GENERIC_WRITE, 0, NULL, OPEN_ALWAYS, FILE_ATTRIBUTE_NORMAL, NULL);
  mine = h != INVALID_HANDLE_VALUE; // never closed: ours until the end
  someone = !mine && GetLastError() == ERROR_SHARING_VIOLATION;
#else
  int fd = open(lockPath, O_RDWR | O_CREAT | O_CLOEXEC, 0644);
  if (fd < 0)
    return false;
  mine = !flock(fd, LOCK_EX | LOCK_NB);
  someone = !mine && (errno == EWOULDBLOCK || errno == EAGAIN);
  if (!mine)
    close(fd);
#endif
  return mine;
}

static bool hand_over(const char *file) {
  char tmp[sizeof askPath + 8];
  snprintf(tmp, sizeof tmp, "%s.tmp", askPath);
  FILE *f = fopen(tmp, "wb");
  if (!f)
    return false;
  bool ok = fputs(file, f) >= 0;
  ok = !fclose(f) && ok;
#ifdef _WIN32
  ok = ok && MoveFileExA(tmp, askPath, MOVEFILE_REPLACE_EXISTING);
  AllowSetForegroundWindow(ASFW_ANY); // the click was ours: the open window may come to the front with it
#else
  ok = ok && !rename(tmp, askPath);
#endif
  if (!ok)
    remove(tmp);
  return ok;
}

bool pd_open_start(const char *data, const char *file) {
  snprintf(lockPath, sizeof lockPath, "%s/pokedaisy.lock", data);
  snprintf(askPath, sizeof askPath, "%s/open-game.txt", data);
  if (claim()) {
    remove(askPath); // left for one that closed before it looked
    return false;
  }
  return file && someone && hand_over(file);
}

bool pd_open_take(char *out, size_t size) {
  static time_t tried;
  if (!mine) { // SETTINGS FILE's start over: the old program may still have been closing when we started
    const time_t now = time(NULL);
    if (!lockPath[0] || now == tried)
      return false;
    tried = now;
    if (!claim())
      return false;
  }
  if (access(askPath, F_OK))
    return false;
  FILE *f = fopen(askPath, "rb");
  if (!f)
    return false;
  const size_t n = fread(out, 1, size - 1, f);
  out[n] = 0;
  const bool whole = feof(f) != 0;
  fclose(f);
  remove(askPath);
  return n && whole;
}
