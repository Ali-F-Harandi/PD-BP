// The DS spike's benchmark in the dev build (dsbench_dev.c).
#ifndef DSBENCH_DEV_H
#define DSBENCH_DEV_H

#if defined(PD_DEV) && defined(PD_DS_SPIKE)
void dsbench_dev_run(const char* line);
#endif

#endif
