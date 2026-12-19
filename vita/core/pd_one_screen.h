// The PS Vita's additions to the shared companion and library (3ds/core, 3ds/host), kept here so 3ds/ stays as it is.
//
// vita/core and vita/host hold copies of the few shared files the Vita changes (pd_library*.c, pd_session.c/.h); the
// build compiles them in place of the originals. Every struct and enum of the shared headers stays as upstream has it,
// so the files that aren't copied still agree with the copies. When upstream changes one of the copied files, bring
// the change over by hand (each copy's own changes are marked "one screen" / "the Vita").
#ifndef PD_ONE_SCREEN_H
#define PD_ONE_SCREEN_H

#include <stdbool.h>
#include <stdint.h>

struct pd_library;

// The one-screen host's own settings: kept in the host's file (vita.ini), not settings.ini, so the shared
// struct pd_settings stays upstream's. (CLICK SOUND is the shared pd_settings.clickSound.)
struct pd_one_screen_prefs {
    bool companionPanel; // COMPANION VIEW: SIDE PANEL (beside the game); off = WINDOW (over it, the app's default)
    bool backgroundOff;  // BACKGROUND: OFF (black behind the screens); off = ANIMATED, the theme's
    int overlayFrame;    // OVERLAY: the frame around the game (the app's built-in ones): PD_FRAME_*
};
extern struct pd_one_screen_prefs pd_one_screen;

enum { PD_FRAME_NONE, PD_FRAME_DAISY, PD_FRAME_BEZEL, PD_FRAMES };
static inline const char* pd_frame_name(int frame) {
    return frame == PD_FRAME_DAISY ? "DAISY" : frame == PD_FRAME_BEZEL ? "BEZEL" : "NONE";
}

// --- the library (vita/core/pd_library*.c) ---

// The touch screen's page at [w] x [h] (at most 480 x 272) instead of 320 x 240, its backdrop filled with [clear] alone
// (0xRRGGBB, which the host shows see-through), or -1 for the 3DS's own; and SETTINGS > SCREEN gets COMPANION VIEW,
// BACKGROUND and OVERLAY, SOUND gets CLICK SOUND. Call before pd_library_init.
void pd_library_screen(int w, int h, int64_t clear);
// The words on the top screen's hint bar as last drawn (pd_library_draw_top), for a host that shows the hints itself.
extern char lib_last_hint[128];
// Which screen of the page shows (not the cursor): it changes when a pick-list, a dialog or one of the save tools'
// screens opens or closes. A host with transitions animates between two.
uint32_t pd_library_screen_key(const struct pd_library* l);
// The library's own rows changed pd_one_screen: the host keeps it (defined by the host).
void pd_one_screen_changed(void);

// Inside the library's copies.
#define LIB_W_MAX 480
#define LIB_H_MAX 272
extern bool lib_one_screen;
extern int64_t lib_page_clear;
uint32_t lib_saves_screen(const struct pd_library* l);

#endif
