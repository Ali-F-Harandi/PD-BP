/* The web companion: the core's companion screen on another device's browser, over the local network. The page is a
 * second screen: it shows the companion whether or not the companion is open in the game, and a tap on it works the
 * companion without pressing a game button. */
#ifndef POKEDAISY_WEB_H
#define POKEDAISY_WEB_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

/* Starts / stops the server. Returns false when it could not listen (another program has the port). */
bool web_start(void);
void web_stop(void);
bool web_running(void);

/* "http://192.168.1.20:8422/abcd2345/" and "192.168.1.20:8422/abcd2345": what the player types on the other device. The
 * code after the port is new each time the server starts: without it the server answers nothing. */
const char *web_url(void);
const char *web_address(void);

/* The page's latest tap over the companion picture, in 0..65535, or down = 0. The core asks for it each frame through
 * PD_ENV_WEB_COMPANION; it never reaches the game. A press the page stops reporting (a closed tab) ends after a moment. */
void web_touch(int *x, int *y, int *down);

/* A new game (or the game list): forget the last picture and any tap. */
void web_clear_frame(void);

/* The core's companion picture for the page: w x h XRGB8888. The page always asks for this, so the core sends it every
 * frame while the server is on. */
void web_panel(const void *pixels, int w, int h);

#endif
