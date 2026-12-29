// The left stick beside the D-pad in a 3DS game (pd_stick.h).
#include "pd_stick.h"

#include <stdio.h>

static int failures;
#define CHECK(c, what) \
  do { \
    if (!(c)) { \
      failures++; \
      printf("FAIL %s:%d: %s\n", __FILE__, __LINE__, what); \
    } \
  } while (0)

enum { A, UP, DOWN, LEFT, RIGHT, SUP, SDOWN, SLEFT, SRIGHT };
static const struct pd_stick_dir dirs[] = {{UP, SUP}, {DOWN, SDOWN}, {LEFT, SLEFT}, {RIGHT, SRIGHT}};
#define B(k) (1u << (k))
static unsigned apart(unsigned held, unsigned pad) { return pd_stick_apart(held, pad, dirs, 4); }

int main(void) {
  for (int i = 0; i < 4; i++) {
    const unsigned pad = B(dirs[i].pad), stick = B(dirs[i].stick);
    CHECK(apart(pad | stick, 0) == stick, "the stick alone isn't the D-pad");
    CHECK(apart(pad, pad) == pad, "the D-pad alone is");
    CHECK(apart(pad | stick, pad) == (pad | stick), "both the same way: the D-pad's stays");
  }
  CHECK(apart(B(UP) | B(SUP) | B(LEFT), B(LEFT)) == (B(SUP) | B(LEFT)), "the stick up, the D-pad left: only left");
  CHECK(apart(B(A) | B(UP) | B(SUP), 0) == (B(A) | B(SUP)), "the buttons stay");
  CHECK(apart(0, B(UP)) == 0, "nothing held after a reset, whatever the D-pad last said");
  if (!failures)
    printf("stick: ok\n");
  return failures != 0;
}
