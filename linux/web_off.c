/* web.h for a host without the web companion: the Switch build opens no socket (docs/plans/switch-port.md). Every call
 * answers "off", so the host's paths that ask need no change. */
#include "web.h"

bool web_start(void) { return false; }
void web_stop(void) {}
bool web_running(void) { return false; }
const char *web_url(void) { return ""; }
const char *web_address(void) { return ""; }
void web_touch(int *x, int *y, int *down) {
  *x = *y = *down = 0;
}
void web_clear_frame(void) {}
void web_panel(const void *pixels, int w, int h) {
  (void)pixels;
  (void)w;
  (void)h;
}
unsigned web_game_buttons(void) { return 0; }
bool web_ff_on(void) { return false; }
void web_set_game(int ds) { (void)ds; }
