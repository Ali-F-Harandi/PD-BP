/* A core's side of PD_ENV_GET_LOOK (pd_env.h): VIEW MODERN and the smooth fonts in its companion window, drawn with the
 * host's own functions at the host's own pixels. Header only, for the C and C++ cores alike. */
#ifndef PD_LOOK_LEND_H
#define PD_LOOK_LEND_H

#ifdef __cplusplus
extern "C" {
#endif

#include <stdbool.h>
#include <string.h>

#include "pd_env.h"
#include "pd_modern.h"
#include "pd_ui.h"

/* Asks the host about a [w] x [h] window picture (in the core's units). The first answer installs the host's drawing,
 * suspended (pd_modern_suspend): it is put on only while a window is drawn finer. Returns the host's scale, 0 without. */
static inline int pd_look_lend_ask(bool (*env)(unsigned, void *), int w, int h, bool *lent) {
  struct pd_look_lend l;
  memset(&l, 0, sizeof l);
  l.version = PD_LOOK_VERSION;
  l.src_w = w;
  l.src_h = h;
  if (!env || w <= 0 || h <= 0 || !env(PD_ENV_GET_LOOK, &l) || !l.shapes || !l.text)
    return 0;
  if (!*lent) {
    *lent = true;
    pd_modern_install(l.shapes, l.text);
    pd_modern_suspend(true);
  }
  return l.scale;
}

/* The pixels a unit to draw the window at: the host's scale, at most 4 (past it the host smooths the picture up), while
 * the settings want MODERN or a smooth font; else 1. */
static inline int pd_look_lend_fine(int scale, const struct pd_settings *s) {
  if (scale < 2 || !pd_wants_fine_canvas(s))
    return 1;
  return scale > 4 ? 4 : scale;
}

/* MY LOOK's COMPANION BACKGROUND (PD_ENV_GET_BACKDROP): call before each companion draw with the core's settings (its
 * DARK MODE); the shared pd_ui_draw then asks the host, whose game list picks the picture, in place of the backdrop. */
static bool (*pd_look_backdrop_env)(unsigned, void *);
static const struct pd_settings *pd_look_backdrop_settings;
static inline bool pd_look_backdrop_draw(struct pd_canvas *b) {
  const struct pd_settings *s = pd_look_backdrop_settings;
  const int k = b->s > 1 ? b->s : 1, w = b->w * k, h = b->h * k;
  if (!pd_look_backdrop_env || !s || w <= 0 || h <= 0 || w > 4096 || h > 4096)
    return false;
  struct pd_backdrop_lend r;
  memset(&r, 0, sizeof r);
  r.version = PD_BACKDROP_VERSION;
  r.w = w, r.h = h; // which 0: the host's own pick (its game list's SETTINGS)
  r.dark = s->darkMode;
  if (!pd_look_backdrop_env(PD_ENV_GET_BACKDROP, &r) || r.version != PD_BACKDROP_VERSION || !r.px)
    return false;
  memcpy(b->px, r.px, (size_t)w * h * 4);
  return true;
}
static inline void pd_look_backdrop_use(bool (*env)(unsigned, void *), const struct pd_settings *s) {
  pd_look_backdrop_env = env;
  pd_look_backdrop_settings = s;
  pd_ui_backdrop_hook = env && s ? pd_look_backdrop_draw : NULL;
}

/* The core is going: its drawing is the host's no longer. */
static inline void pd_look_lend_end(bool *lent) {
  if (!*lent)
    return;
  pd_modern_install(NULL, NULL);
  pd_modern_suspend(false);
  pd_look_backdrop_use(NULL, NULL);
  *lent = false;
}

#ifdef __cplusplus
}
#endif

#endif
