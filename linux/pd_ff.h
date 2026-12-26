// How many game frames fast-forward runs before it draws one, and when a screen's refresh paces a game badly (main.c's
// loop). Kept apart so test_ff.c can check them.
#ifndef PD_FF_H
#define PD_FF_H

/* refreshMs: the game's own frame time (16.7 ms). costMs: what one emulated frame took. ffSpeed: FF SPEED, 0 = MAX, else 2x..10x.
 *
 * A frame that fills a refresh by itself (a DS game on the Switch) gets no second one: it went no faster, its picture came
 * half as often and its sound kept every other sample (Discord, 1.7.2-beta.2).
 * Any other game runs the speed asked for, as up to 1.7.1. Never fewer because they don't fit in one refresh: with a screen
 * that waits for its refresh, two 9 ms frames take two refreshes, which is 1x again (1.7.2-beta.2 to beta.6: FF did nothing
 * on an RG34XXSP, and on a Steam Deck it was slower than GAME SPEED's 2x).
 * MAX: what fits in 80% of a refresh; when that's under two, what fits in two refreshes, so it's faster than 1x where it can be. */
static inline int pd_ff_runs(double refreshMs, double costMs, int ffSpeed) {
  if (costMs <= 0)
    costMs = 4;
  if (costMs >= refreshMs)
    return 1;
  int runs = ffSpeed;
  if (!runs) {
    runs = (int)(0.8 * refreshMs / costMs);
    if (runs < 2)
      runs = (int)(1.8 * refreshMs / costMs);
  }
  return runs < 2 ? 2 : runs > 30 ? 30 : runs;
}

/* The screen's refresh holds the game back: a turn takes over a fifth more than one refresh (frameMs) while the core's part
 * of it (coreMs) would fit in one. A core that fills the refresh by itself is slow, not held back. */
static inline int pd_pacing_waits(double frameMs, double coreMs, int screenHz) {
  const double refreshMs = screenHz > 0 ? 1000.0 / screenHz : 0;
  return refreshMs > 0 && frameMs > 1.2 * refreshMs && coreMs < 0.9 * refreshMs;
}

#endif
