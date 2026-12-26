// Fast-forward's frames a picture (pd_ff.h), and the speed they come to on a screen that waits for its refresh.
#include "pd_ff.h"

#include <math.h>
#include <stdio.h>

static int failures;
#define CHECK(c, ...) \
  do { \
    if (!(c)) { \
      failures++; \
      printf("FAIL %s:%d: ", __FILE__, __LINE__); \
      printf(__VA_ARGS__); \
      printf("\n"); \
    } \
  } while (0)

#define REFRESH (1000.0 / 60)
// Game speed with vsync: the frames of one turn over the refreshes the turn takes.
static double speed(double cost, int ff) {
  const int n = pd_ff_runs(REFRESH, cost, ff);
  return n / ceil(n * cost / REFRESH);
}

int main(void) {
  // A frame that fills the refresh: no second one.
  CHECK(pd_ff_runs(REFRESH, 17, 0) == 1 && pd_ff_runs(REFRESH, 25, 4) == 1, "a DS game on the Switch runs one");
  // The speed asked for, whether or not it fits a refresh.
  for (int ff = 2; ff <= 10; ff++)
    CHECK(pd_ff_runs(REFRESH, 9, ff) == ff && pd_ff_runs(REFRESH, 1, ff) == ff, "%dx runs %d", ff, pd_ff_runs(REFRESH, 9, ff));
  // FireRed on an RG34XXSP (9 ms), Boundless Black 2 on a Steam Deck with FF SPEED 3x: faster than 1x.
  CHECK(speed(9, 0) > 1.4, "MAX at 9 ms a frame is %.2fx", speed(9, 0));
  CHECK(speed(9, 3) > 1.4, "3x at 9 ms a frame is %.2fx", speed(9, 3));
  // MAX on a fast computer: what fits in 80% of a refresh, as before; never over 30, never under two.
  CHECK(pd_ff_runs(REFRESH, 2, 0) == 6, "MAX at 2 ms runs %d", pd_ff_runs(REFRESH, 2, 0));
  CHECK(pd_ff_runs(REFRESH, 0.1, 0) == 30, "MAX's cap");
  for (double c = 0.5; c < REFRESH; c += 0.25)
    for (int ff = 0; ff <= 10; ff++)
      CHECK(pd_ff_runs(REFRESH, c, ff) >= 2 && speed(c, ff) >= 0.99, "%.2f ms, FF %d: %.2fx", c, ff, speed(c, ff));
  // Paced by the screen: 41 ms a turn with the core at 9.8 (Pokemon Y on an M1, 40% speed) goes to the timer.
  CHECK(pd_pacing_waits(41, 9.8, 60), "a held back game is paced by the timer");
  CHECK(!pd_pacing_waits(16.7, 9.8, 60) && !pd_pacing_waits(18, 12, 60), "a game at its speed stays with the screen");
  CHECK(!pd_pacing_waits(33.3, 18, 60), "a core over the refresh is slow, not held back");
  CHECK(!pd_pacing_waits(41, 9.8, 0), "a screen with no known refresh");
  // Not timed yet.
  CHECK(pd_ff_runs(REFRESH, 0, 0) == 3, "the first frame's guess");
  if (failures)
    return 1;
  printf("pd_ff: ok\n");
  return 0;
}
