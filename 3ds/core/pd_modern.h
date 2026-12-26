// VIEW MODERN and the smooth fonts, as the shared drawing code sees them: two sets of functions a host may install
// (linux/modern/pd_modern.c: the desktop hosts). Without them everything draws its pixels as before (the 3DS, the Vita).
// Positions and sizes are the canvas's own units; a host that draws MODERN makes its canvas with pd_canvas_init_scaled, so a
// unit is several of the screen's pixels and shapes and letters use all of them.
#ifndef PD_MODERN_H
#define PD_MODERN_H

#ifdef __cplusplus
extern "C" {
#endif

#include <stdbool.h>
#include <stdint.h>

#include "pd_canvas.h"

struct pd_settings;

// FONT TYPE, in the app's order (AppFont): the first two are the pixel fonts every host has.
enum pd_font_type { PD_FONT_SMALL, PD_FONT_PIXEL, PD_FONT_MODERN, PD_FONT_SMOOTH, PD_FONT_SMOOTH_BOLD, PD_FONT_TYPES };
extern const char* const PD_FONT_TYPE_NAMES[PD_FONT_TYPES];

struct pd_smooth_ops {
    void (*face)(int type); // which of them draws from now on
    // A run of text with its capitals where Pixel Operator's are in a line at [y], at [scale] times the size, its letters
    // [num] / [den] as wide; returns the advance. No canvas: only the width (rounded up).
    int (*text)(struct pd_canvas* c, int x, int y, const char* utf8, uint32_t color, int scale, int num, int den);
    // FONT SIZE: the letters from now on at [percent] of their size, their middle where it was.
    void (*size)(int percent);
};

// FONT SIZE (the app's AppFontSize: SMALL 80%, MEDIUM, LARGE 125%; MORE SIZES' slider as five more steps): the text only,
// paddings stay. Where a canvas has whole screen pixels to spare (pd_canvas_init_scaled) a pixel font's pixel takes
// [percent] of them, rounded to whole ones; a smooth font any size. 100 at one pixel a unit (the 3DS).
#define PD_FONT_SIZE_MIN 50
#define PD_FONT_SIZE_MAX 200
#define PD_FONT_SIZES 8
extern const int PD_FONT_SIZE_PERCENT[PD_FONT_SIZES];
extern const char* const PD_FONT_SIZE_NAMES[PD_FONT_SIZES];
// The list's entry nearest the settings' size, and its name ("SMALL", "150%"; a size off the list as its percent).
int pd_font_size_index(const struct pd_settings* s);
const char* pd_font_size_name(const struct pd_settings* s);

struct pd_modern_ops {
    // A filled rounded box, its colour going from [top] to [low]; [alpha] 0-255.
    void (*box)(struct pd_canvas* c, float x, float y, float w, float h, float r, uint32_t top, uint32_t low, int alpha);
    // The line round one, [width] wide inside the box's edge.
    void (*frame)(struct pd_canvas* c, float x, float y, float w, float h, float r, float width, uint32_t color, int alpha);
    // The soft shadow a card stands on (nothing under the card itself).
    void (*shadow)(struct pd_canvas* c, float x, float y, float w, float h, float r);
    // ModernButtons.kt's modernButton: a light one (a pale wash of the accent), or a solid one in [base].
    void (*button)(struct pd_canvas* c, float x, float y, float w, float h, bool solid, uint32_t base);
    void (*triangle)(struct pd_canvas* c, float x, float y, float size, enum pd_dir dir, uint32_t color);
    // A label as MODERN writes it ("SAVE EDITOR" -> "Save editor": ModernCase.kt). Text that isn't all capitals comes back
    // as it is; what comes back stays good until many more labels were asked for.
    const char* (*label)(const char* utf8);
    // The colours [shadow] and [button] go by from now on (PD_LOOK_VERSION 2): the accent the light buttons are a wash of, the
    // list's paper and DARK MODE. pd_look_apply gives them each time, so a core's companion (its own DARK MODE, IN GAME's
    // GAME COLORS) and the host's own screens each draw in theirs. NULL: the host's own look throughout.
    void (*colors)(uint32_t accent, uint32_t paper, bool dark);
};

// What a host can draw, set once before the first pd_look_apply (NULL = it can't).
void pd_modern_install(const struct pd_modern_ops* shapes, const struct pd_smooth_ops* text);
bool pd_modern_installed(void);
// What was installed (NULL, NULL for none): a host hands them to its cores (PD_ENV_GET_LOOK).
void pd_modern_installed_ops(const struct pd_modern_ops** shapes, const struct pd_smooth_ops** text);
// While suspended, pd_modern_apply leaves both off whatever the settings say: a core that draws at the screen's own pixels
// only part of the time (the companion's window, not the HUD) suspends them for the rest; suspending turns them off at
// once. Off to start with.
void pd_modern_suspend(bool off);
// What's on now, as pd_look_apply last saw the settings (VIEW, FONT TYPE); NULL = the pixel look, a pixel font.
extern const struct pd_modern_ops* pd_modern;
extern const struct pd_smooth_ops* pd_smooth;

// FONT TYPE as one number (settings keep it in two parts), and picking one.
int pd_font_type(const struct pd_settings* s);
void pd_font_type_pick(struct pd_settings* s, int type);
// VIEW: MODERN puts its own font on and RETRO's back (the app's AppViews).
void pd_view_pick(struct pd_settings* s, bool modern);
// Whether these settings draw at the screen's own resolution (pd_canvas_init_scaled): MODERN, or a smooth font.
bool pd_wants_fine_canvas(const struct pd_settings* s);

// For pd_look_apply: VIEW and FONT TYPE as the settings have them (NULL keeps the last).
void pd_modern_apply(const struct pd_settings* s);

#ifdef __cplusplus
}
#endif

#endif
