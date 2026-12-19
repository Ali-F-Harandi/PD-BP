/* The lower panel of a two-screen handheld in gamescope's Game Mode (ArmadaOS on the AYN Thor), leased from gamescope.
 * gamescope shows one window on one panel there and lends the other to a program that asks (wp_drm_lease_device_v1). The
 * host draws its second screen into a picture in memory; this puts that picture on the panel and reads its touch screen.
 * docs/plans/desktop-parity.md, "The companion on a second screen". Linux only: elsewhere nothing is ever offered. */
#ifndef PD_SECOND_PANEL_H
#define PD_SECOND_PANEL_H
#include <stdbool.h>
#include <stdint.h>

enum panel_touch { PANEL_TOUCH_NONE, PANEL_TOUCH_DOWN, PANEL_TOUCH_MOVE, PANEL_TOUCH_UP };

#if defined(__linux__) && !defined(PD_SWITCH)
/* Whether this session's gamescope lends a built-in panel. Asks once, at the start; nothing is taken yet. */
bool second_panel_offered(void);
/* Takes the panel and turns it on: its upright size in [w], [h]. False when gamescope won't give it now; the poll goes on
 * asking a few times (the panel's own session may be drawing). */
bool second_panel_open(int *w, int *h);
/* Once a frame: gamescope's answers, the picture waiting for the panel. True while the panel is ours. */
bool second_panel_poll(void);
/* The picture to show, upright, [stride] pixels a row. [px] stays the caller's and has to live until second_panel_close. */
void second_panel_show(const uint32_t *px, int stride);
/* The next touch on it, in the upright picture's pixels; PANEL_TOUCH_NONE when there is no more. */
enum panel_touch second_panel_touch(int *x, int *y);
/* Gives the panel back (the session that was on it returns). */
void second_panel_close(void);
#else
static inline bool second_panel_offered(void) { return false; }
static inline bool second_panel_open(int *w, int *h) { (void)w, (void)h; return false; }
static inline bool second_panel_poll(void) { return false; }
static inline void second_panel_show(const uint32_t *px, int stride) { (void)px, (void)stride; }
static inline enum panel_touch second_panel_touch(int *x, int *y) { (void)x, (void)y; return PANEL_TOUCH_NONE; }
static inline void second_panel_close(void) {}
#endif
#endif
