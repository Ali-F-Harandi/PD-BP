/* dlfcn.h for a host with its core linked in (POCKET_STATIC_CORES): the Switch's .nro is one static program with no
 * dynamic loader, and the Linux build of the same (linux/CMakeLists.txt's POCKET_STATIC_CORES) is how that path is
 * tested. The core is one object whose only global symbols are retro_* (static_cores.cmake), so dlopen knows it by
 * the file name the host asks for and dlsym finds its entry points in a table (static_cores.c). */
#ifndef PD_STATIC_DL_H
#define PD_STATIC_DL_H

#ifndef POCKET_STATIC_CORES
#error "static_dl.h is the stand-in for dlfcn.h in a build with POCKET_STATIC_CORES"
#endif
#include <stddef.h>
#include <string.h>

#define RTLD_NOW 0
#define RTLD_LOCAL 0

struct pd_static_sym {
  const char *name;
  void *fn;
};
struct pd_static_core {
  const char *file; // the core's file name as the host asks for it ("pokedaisy_gbc_libretro.so")
  const struct pd_static_sym *syms;
};
extern const struct pd_static_core pd_static_cores[]; // ends with a { NULL, NULL }

static const char *pd_static_error;

static inline void *dlopen(const char *path, int mode) {
  (void)mode;
  const char *name = path ? strrchr(path, '/') : NULL;
  name = name ? name + 1 : path;
  for (const struct pd_static_core *c = pd_static_cores; name && c->file; c++)
    if (!strcmp(c->file, name))
      return (void *)c;
  pd_static_error = "this build has no such core";
  return NULL;
}
static inline void *dlsym(void *handle, const char *symbol) {
  const struct pd_static_core *c = (const struct pd_static_core *)handle;
  for (const struct pd_static_sym *s = c ? c->syms : NULL; s && s->name; s++)
    if (!strcmp(s->name, symbol))
      return s->fn;
  pd_static_error = "no such symbol in the linked core";
  return NULL;
}
static inline int dlclose(void *handle) {
  (void)handle; // the core stays linked: its next game starts with retro_init again
  return 0;
}
static inline const char *dlerror(void) {
  const char *e = pd_static_error;
  pd_static_error = NULL;
  return e;
}

#endif
