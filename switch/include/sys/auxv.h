/* sys/auxv.h for the Switch build of the DS core: libnx has no auxiliary vector, so DSperate's question "does this CPU
 * have AES instructions?" (crypto/aes.c, the DSi engine) is answered no and it takes its plain C cipher. */
#ifndef PD_SWITCH_AUXV_H
#define PD_SWITCH_AUXV_H

#ifndef __SWITCH__
#error "switch/include/sys/auxv.h is the Switch stand-in for sys/auxv.h"
#endif
#define AT_HWCAP 16
#define AT_HWCAP2 26
static inline unsigned long getauxval(unsigned long type) {
  (void)type;
  return 0;
}

#endif
