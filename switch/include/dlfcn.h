/* dlfcn.h for the Switch build's DS engine (pk_nds_platform.cpp: melonDS's Platform::DynamicLibrary, which only an
 * OpenGL renderer asks for). A .nro has no dynamic loader and the Switch build draws on the CPU, so nothing loads. */
#ifndef PD_SWITCH_DLFCN_H
#define PD_SWITCH_DLFCN_H

#ifndef __SWITCH__
#error "switch/include/dlfcn.h is the Switch stand-in for dlfcn.h"
#endif
#define RTLD_LAZY 1
#define RTLD_NOW 2
#define RTLD_LOCAL 0
#define RTLD_GLOBAL 0x100
static inline void *dlopen(const char *file, int mode) {
  (void)file;
  (void)mode;
  return 0;
}
static inline void *dlsym(void *handle, const char *name) {
  (void)handle;
  (void)name;
  return 0;
}
static inline int dlclose(void *handle) {
  (void)handle;
  return 0;
}
static inline char *dlerror(void) {
  return (char *)"no dynamic libraries on the Switch";
}

#endif
