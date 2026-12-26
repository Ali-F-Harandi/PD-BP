/* What DSperate's recompiler and its drawing threads ask of the console (switch/dsperate/dsperate_switch.py's edits call
 * this; GPL-3.0-or-later, as DSperate). */
#ifndef PD_DSPERATE_CODE_MEMORY_H
#define PD_DSPERATE_CODE_MEMORY_H

#include <cstddef>
#include <cstdint>

namespace pd_switch {

/* The code memory: read and run at `base`, written at base + delta. Only one at a time. */
struct Code {
  uint8_t *base = nullptr;
  size_t size = 0;
  ptrdiff_t delta = 0;
};
extern Code code;

/* Where to write the byte that is read and run at p. An address outside the code memory (the translator's own buffer)
 * is written where it is. */
inline uint8_t *code_rw(uint8_t *p) {
  return static_cast<size_t>(p - code.base) < code.size ? p + code.delta : p;
}

/* size bytes of code memory (a multiple of 4096), zeroed, or null, said in the log. code_close gives it back. */
uint8_t *code_open(size_t size);
void code_close();

/* Moves the calling thread off the emulation's core: 0 to core 2, 1 to core 0, and so on in turn. */
void place_thread(int index);

} // namespace pd_switch

#endif
