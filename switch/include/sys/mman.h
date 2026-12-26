/* sys/mman.h for the Switch build of the DS core (DSperate; docs/plans/switch-port.md). libnx gives a
 * homebrew program no memory mapping, so this answers DSperate's two uses without one, and none of DSperate's own
 * sources is edited:
 *  - an anonymous block (its page tables): zeroed memory from the heap. Linux only backs the pages it touches; here all
 *    of it is allocated (16 MB a table).
 *  - a file's bytes (a ROM): refused with ENODEV, and DSperate reads the ROM into memory instead (nds.cpp's fallback
 *    when the error starts "mmap: ").
 * Nothing is ever executable or protected: mprotect says no, and DSperate's recompiler has its
 * memory from switch/dsperate/code_memory.cpp. */
#ifndef PD_SWITCH_MMAN_H
#define PD_SWITCH_MMAN_H

#ifndef __SWITCH__
#error "switch/include/sys/mman.h is the Switch stand-in for sys/mman.h"
#endif
#include <errno.h>
#include <stddef.h>
#include <stdlib.h>
#include <string.h>
#include <sys/types.h>

#define PROT_NONE 0
#define PROT_READ 1
#define PROT_WRITE 2
#define PROT_EXEC 4

#define MAP_SHARED 0x01
#define MAP_PRIVATE 0x02
#define MAP_FIXED 0x10
#define MAP_ANONYMOUS 0x20
#define MAP_ANON MAP_ANONYMOUS
#define MAP_NORESERVE 0x4000
#define MAP_FAILED ((void *)-1)

static inline void *mmap(void *addr, size_t len, int prot, int flags, int fd, off_t offset) {
  (void)fd;
  (void)offset;
  if (addr || len == 0 || (prot & PROT_EXEC) || (flags & MAP_FIXED) || !(flags & MAP_ANONYMOUS)) {
    errno = ENODEV;
    return MAP_FAILED;
  }
  void *p = aligned_alloc(4096, (len + 4095) & ~(size_t)4095);
  if (!p) {
    errno = ENOMEM;
    return MAP_FAILED;
  }
  memset(p, 0, len);
  return p;
}
static inline int munmap(void *addr, size_t len) {
  (void)len;
  free(addr); // only ever one of mmap's own blocks: a file mapping was never made
  return 0;
}
static inline int mprotect(void *addr, size_t len, int prot) {
  (void)addr;
  (void)len;
  (void)prot;
  errno = ENOSYS;
  return -1;
}
static inline int madvise(void *addr, size_t len, int advice) {
  (void)addr;
  (void)len;
  (void)advice;
  return 0;
}

#endif
