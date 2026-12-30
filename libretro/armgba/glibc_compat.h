/* Force-included in every C file of the aarch64 Linux build, so the core loads on any aarch64 glibc (2.17 on), whatever
 * glibc built it: glibc 2.27 gave expf and powf new versions, 2.29 exp, log and pow (the Brick has 2.33): bind them to the
 * base version every aarch64 glibc still has. stat / fstat (2.33) and pthread_create / pthread_join (2.34) are
 * glibc_compat.c's: armGBA's own calls are in LTO objects, where a .symver here doesn't hold. */
#if defined(__aarch64__) && defined(__linux__) && !defined(__ANDROID__)
__asm__(".symver exp,exp@GLIBC_2.17");
__asm__(".symver log,log@GLIBC_2.17");
__asm__(".symver pow,pow@GLIBC_2.17");
__asm__(".symver powf,powf@GLIBC_2.17");
__asm__(".symver expf,expf@GLIBC_2.17"); // GCC calls it for an exp() of floats
/* glibc 2.34 moved the dl calls into libc under new versions (FF MUSIC STEADY's look for the mGBA core beside this one):
 * the base ones, libdl's before. */
__asm__(".symver dlopen,dlopen@GLIBC_2.17");
__asm__(".symver dlsym,dlsym@GLIBC_2.17");
__asm__(".symver dladdr,dladdr@GLIBC_2.17");
#endif
