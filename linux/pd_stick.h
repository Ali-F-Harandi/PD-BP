#ifndef PD_STICK_H
#define PD_STICK_H
/* The left stick is the D-pad too, in the menus and in every game that has only a D-pad. A 3DS game has both, the stick
 * as its Circle Pad: there the D-pad's directions that only the stick holds are kept from the game (Ultra Sun calls a
 * ride Pokemon with the D-pad, so walking with the stick called one at every step). */
struct pd_stick_dir { int pad, stick; }; // a direction's key, and the stick's own key for it

/* [held] without the directions only the stick holds; [padHeld] is what the D-pad, the keyboard or a hat holds. */
static inline unsigned pd_stick_apart(unsigned held, unsigned padHeld, const struct pd_stick_dir *dirs, int n) {
  unsigned keys = held;
  for (int i = 0; i < n; i++)
    if ((held & (1u << dirs[i].stick)) && !(padHeld & (1u << dirs[i].pad)))
      keys &= ~(1u << dirs[i].pad);
  return keys;
}
#endif
