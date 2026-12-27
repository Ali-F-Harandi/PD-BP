/* The ask for support, as the app's (SupportAsk.kt, PlayClock.kt): the game list shows it at a few points of play, closer
 * together early and further apart as a player stays. REMIND ME LATER or a site picked asks at the next point, NO THANKS skips
 * one, I ALREADY SUPPORT ends it for good. Two asks are never closer than ten hours of play. gen_support_qr.py --check holds the
 * hours and the sites to the app's. */
#ifndef PD_SUPPORT_H
#define PD_SUPPORT_H

#include <stdbool.h>
#include <stdint.h>

#define PD_SUPPORT_HOUR 3600000LL /* play time is in milliseconds */
#define PD_SUPPORT_NEVER INT64_MAX

enum { PD_SUPPORT_LATER, PD_SUPPORT_NO_THANKS, PD_SUPPORT_SUPPORTER };
enum { PD_SUPPORT_SITES = 3 };

struct pd_support {
    int64_t played;  /* play so far */
    int64_t askAt;   /* the play the next ask is due at */
    bool supporter;  /* no more asks */
    int64_t last;    /* the clock's last tick, -1 = not running */
    int64_t unsaved; /* play since pd_support_tick last said to save */
};

struct pd_support_site {
    const char* name; /* the sites' own names: not translated */
    const char* url;
};
extern const struct pd_support_site pd_support_sites[PD_SUPPORT_SITES];

/* Each site's address as a QR code, for a device with no browser of its own (pd_support_qr_gen.c). */
#define PD_SUPPORT_QR 29
extern const uint32_t pd_support_qr[PD_SUPPORT_SITES][PD_SUPPORT_QR];
/* Their marks, then the heart: rows of letters, NULL past the last. */
#define PD_SUPPORT_MARK 16
extern const char* const pd_support_marks[PD_SUPPORT_SITES + 1][PD_SUPPORT_MARK];

void pd_support_init(struct pd_support* s);
bool pd_support_due(const struct pd_support* s);
/* What the player answered; a site picked is PD_SUPPORT_LATER. */
void pd_support_answer(struct pd_support* s, int answer);
/* Now and then while a game is open: [now] in ms from any start, [playing] = it's going forward in front. The time since the
 * last tick counts only then, a step at most a minute (a stall or a sleep adds no lump). True once 30 s have gathered since it
 * last said so: time to save. pd_support_stop as the game closes or goes to the background: the time away never counts. */
bool pd_support_tick(struct pd_support* s, int64_t now, bool playing);
void pd_support_stop(struct pd_support* s);

/* Three lines of a settings file ("support_played=...") and back: write gives the length, read true when the line was one. */
int pd_support_write(const struct pd_support* s, char* out, int cap);
bool pd_support_read(struct pd_support* s, const char* line);

/* The window (the app's SupportWindow): a tile a site, NO THANKS and REMIND ME LATER, I ALREADY SUPPORT under them. The host
 * shows it over its game list and does what's chosen: a site's address in a browser where there is one, or the site's code
 * (pd_support_show_code) where there isn't. Drawn in units, so it's the same on a 320 x 240 screen and a TV. */
enum { PD_SUPPORT_NOTHING, PD_SUPPORT_CHOSE_LATER, PD_SUPPORT_CHOSE_NO, PD_SUPPORT_CHOSE_SUPPORTER, PD_SUPPORT_CHOSE_SITE };

struct pd_support_window {
    bool open;
    int code;                 /* the site whose code is shown, -1 = the question */
    int cursor;               /* 0..2 the sites, 3 NO THANKS, 4 REMIND ME LATER, 5 I ALREADY SUPPORT */
    int hit[6][4], frame[4];  /* where each was drawn: x, y, w, h */
};

struct pd_canvas;
void pd_support_open(struct pd_support_window* w);
void pd_support_show_code(struct pd_support_window* w, int site);
void pd_support_move(struct pd_support_window* w, int dx, int dy);
/* A, B and a tap or a click: PD_SUPPORT_CHOSE_*, plus the site's number for a site. Anything chosen closes the window; a code
 * page closes on any of them and says nothing. */
int pd_support_press(struct pd_support_window* w);
int pd_support_back(struct pd_support_window* w);
int pd_support_tap(struct pd_support_window* w, int x, int y);
void pd_support_draw(struct pd_support_window* w, struct pd_canvas* c);

#endif
