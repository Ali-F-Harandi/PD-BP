/* code_memory.h on a PC, for the recompiler's test: the same memory at two addresses as on the console, the one the code
 * is read and run at read-only, so a write that forgets code_rw() ends the test. */
#include "../code_memory.h"

#include <cstdio>
#include <cstdlib>

#ifdef _WIN32
#include <windows.h>
#else
#include <sys/mman.h>
#include <unistd.h>
#endif

namespace pd_switch {

Code code;
int code_opened, code_closed; // counted for the test

static uint8_t *rw;

uint8_t *code_open(size_t size) {
  if (getenv("PD_NO_CODE_MEMORY")) return nullptr; // a console that gives none
  uint8_t *rx = nullptr;
#ifdef _WIN32
  HANDLE h = CreateFileMappingA(INVALID_HANDLE_VALUE, nullptr, PAGE_READWRITE, 0, (DWORD)size, nullptr);
  if (!h) return nullptr;
  rw = static_cast<uint8_t *>(MapViewOfFile(h, FILE_MAP_WRITE, 0, 0, size));
  rx = static_cast<uint8_t *>(MapViewOfFile(h, FILE_MAP_READ, 0, 0, size));
  CloseHandle(h);
#else
  char path[] = "/tmp/pd-code-XXXXXX";
  const int fd = mkstemp(path);
  if (fd < 0) return nullptr;
  unlink(path);
  if (ftruncate(fd, (off_t)size) == 0) {
    void *w = mmap(nullptr, size, PROT_READ | PROT_WRITE, MAP_SHARED, fd, 0);
    void *x = mmap(nullptr, size, PROT_READ, MAP_SHARED, fd, 0);
    if (w != MAP_FAILED && x != MAP_FAILED) rw = static_cast<uint8_t *>(w), rx = static_cast<uint8_t *>(x);
  }
  close(fd);
#endif
  if (!rw || !rx) return nullptr;
  code.base = rx;
  code.size = size;
  code.delta = rw - rx;
  code_opened++;
  return rx;
}

void code_close() {
#ifdef _WIN32
  UnmapViewOfFile(rw);
  UnmapViewOfFile(code.base);
#else
  munmap(rw, code.size);
  munmap(code.base, code.size);
#endif
  code = Code();
  code_closed++;
}

void place_thread(int) {}

} // namespace pd_switch
