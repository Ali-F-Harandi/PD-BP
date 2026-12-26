/* VIEW MODERN's drawing and the smooth fonts for the desktop hosts (and their cores): pd_modern.h's two sets of functions,
 * plus what the game list draws itself. Everything is anti-aliased on the canvas's own pixels, from the app's drawings
 * (ModernButtons.kt, ModernLook.kt, ModernIcons.kt). */
#ifndef PD_LINUX_MODERN_H
#define PD_LINUX_MODERN_H

#include "pd_modern.h"
#include "pd_modern_icons_gen.h"

/* Installs both sets (pd_modern_install); MODERN and the smooth fonts then follow the settings. */
void modern_install(void);

/* A glyph of the icons, [size] units square, in one colour; a tile: white on its own gradient rounded square (TOOLS). */
void modern_icon(struct pd_canvas *c, int glyph, float x, float y, float size, uint32_t color);
void modern_tile(struct pd_canvas *c, int glyph, float x, float y, float size);
/* The PokeDaisy flower, smooth. */
void modern_logo(struct pd_canvas *c, float x, float y, float size);
/* The page behind everything: its wash, two glows and the weave, moved on by [drift] (0 ... 1 of its step). */
void modern_page(struct pd_canvas *c, float drift);
/* Text in the MODERN font at any size: [cap] units the capitals' height, its baseline at [y]; [weight] 0 medium, 1 semibold, 2
 * extra bold. No canvas: the width only. */
float modern_text(struct pd_canvas *c, float x, float y, const char *utf8, float cap, int weight, uint32_t color);
/* A see-through shade of [color] over what's there (a header's round buttons). */
void modern_veil(struct pd_canvas *c, float x, float y, float w, float h, float r, uint32_t color, int alpha);
/* A game with no cover: [back]'s gradient under two soft rings, [label] in bold white letters. */
void modern_cover(struct pd_canvas *c, float x, float y, float size, uint32_t back, uint32_t shadow, const char *label);
/* A round-cornered box in one colour or a gradient, its soft shadow, the focus ring round something. */
void modern_box(struct pd_canvas *c, float x, float y, float w, float h, float r, uint32_t top, uint32_t low);
void modern_shadow(struct pd_canvas *c, float x, float y, float w, float h, float r);
void modern_ring(struct pd_canvas *c, float x, float y, float w, float h, float r, uint32_t color);
/* A label as MODERN writes it, whatever the view (pd_modern_ops.label). */
const char *modern_label(const char *utf8);

#endif
