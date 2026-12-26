#ifndef PD_A64_RUN_H
#define PD_A64_RUN_H
/* Calls the ARM64 function at `entry` (in the code memory, or ending there) with two arguments (a64_run.cpp). */
void a64_run(const void *entry, const void *x0, const void *x1);
#endif
