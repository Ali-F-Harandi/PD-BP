// A small software canvas the companion draws into: 0xRRGGBB pixels, row
// major. Each host converts it for its screen (the 3DS's rotated BGR
// framebuffer, an SDL texture, a PNG). Corners step in whole pixels and text
// is the 1-bit Pixel Operator, so it all stays pixel art (CLAUDE.md: corners
// are pixel art, never smooth arcs).
#ifndef PD_CANVAS_H
#define PD_CANVAS_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

struct pd_canvas {
    int w, h;
    uint32_t* px;
    // Drawing is clipped to this rectangle (pd_clip / pd_unclip).
    int cx0, cy0, cx1, cy1;
    // pd_canvas_limit's rectangle: no clip reaches past it and pd_unclip goes back to it (0 wide = the whole canvas).
    // A redraw of one part of a picture already drawn (a list scrolled): everything outside it stays as it was.
    int lx0, ly0, lx1, ly1;
    // Each canvas pixel is [s] x [s] of [px], whose rows are w * s long (pd_canvas_init_scaled; 0 and 1 = one to one).
    int s;
};

enum pd_dir { PD_LEFT, PD_RIGHT, PD_UP, PD_DOWN };

struct pd_layer {
    uint32_t color;
    int width;
};

void pd_canvas_init(struct pd_canvas* c, int w, int h, uint32_t* px);
// A canvas with room for finer drawing: everything is still placed in [w] x [h], but [px] is w * s by h * s and the smooth
// fonts and VIEW MODERN's shapes (pd_modern.h) use every pixel of it. Pixel art draws as s x s squares.
void pd_canvas_init_scaled(struct pd_canvas* c, int w, int h, uint32_t* px, int s);
static inline int pd_scale_of(const struct pd_canvas* c) { return c->s > 1 ? c->s : 1; }
// For code that writes pixels itself: unit (x, y)'s first pixel, its rows c->w * s apart, and the unit set to [v] (no
// clip: the caller keeps inside). One pixel each on a canvas of one pixel a unit, as before.
static inline uint32_t* pd_at(const struct pd_canvas* c, int x, int y) {
    const int s = pd_scale_of(c);
    return c->px + ((size_t) y * s * c->w + (size_t) x) * s;
}
static inline void pd_put(struct pd_canvas* c, int x, int y, uint32_t v) {
    if (c->s > 1) {
        const int s = c->s;
        uint32_t* p = pd_at(c, x, y);
        for (int j = 0; j < s; j++, p += (size_t) c->w * s)
            for (int i = 0; i < s; i++) p[i] = v;
    } else
        c->px[y * c->w + x] = v;
}
// A w x h area's pixels (w * s by h * s), and copying them out (outside the canvas: 0) or back (inside its clip).
static inline size_t pd_area_pixels(const struct pd_canvas* c, int w, int h) {
    const size_t s = (size_t) pd_scale_of(c);
    return (size_t) w * h * s * s;
}
void pd_canvas_read(const struct pd_canvas* c, int x, int y, int w, int h, uint32_t* out);
// A scratch buffer of at least [n] pixels in *buf, grown as needed (*cap: what it holds); NULL when it can't grow.
uint32_t* pd_scratch(uint32_t** buf, size_t* cap, size_t n);
// Code that draws its pixels itself, a unit one pixel (a game's own art: the GEN 5 battle screen, the map, the card), on a
// finer canvas: pd_units_begin gives [low], the canvas at one pixel a unit (false on a canvas that is one already: draw on
// [c]); pd_units_end puts back each unit drawing changed, as a unit. Units left alone keep their finer pixels.
bool pd_units_begin(struct pd_canvas* c, struct pd_canvas* low);
void pd_units_end(struct pd_canvas* c, const struct pd_canvas* low);
// [src]: w x h units one pixel each, [stride] apart; each drawn as a unit (s x s) inside the clip, as it is.
void pd_blit_units(struct pd_canvas* c, int x, int y, const uint32_t* src, int w, int h, int stride);
// A host that shows the canvas at a whole scale (the desktop cores: Linux, Windows) sets this: the party backdrop's art
// then goes at whole scales too, so its pixels stay even (a ratio fill,
// 1.69 on a Steam Deck, made 2-pixel stripes 2 and 1 pixels by turn and the host's scale made it plain). Off (the 3DS):
// filled by the ratio as before.
extern bool pd_whole_scale_art;
void pd_clip(struct pd_canvas* c, int x, int y, int w, int h);
void pd_unclip(struct pd_canvas* c);
// Limits all drawing to the rectangle until pd_canvas_unlimit (clips set meanwhile are cut to it).
void pd_canvas_limit(struct pd_canvas* c, int x, int y, int w, int h);
void pd_canvas_unlimit(struct pd_canvas* c);

void pd_fill(struct pd_canvas* c, int x, int y, int w, int h, uint32_t color);
// A filled rectangle whose corners step like the app's PixelRoundedShape(r).
void pd_round_rect(struct pd_canvas* c, int x, int y, int w, int h, int r, uint32_t color);
// A pill's or a round button's shape, as the GBA games draw theirs (a type's tag): corners of a true pixel circle of
// radius [r], the pixels its edge only half covers drawn half strong over what's under them, so the curve reads smooth.
// The app's PixelShapes.kt (softCorners) has the same rule.
void pd_soft_rect(struct pd_canvas* c, int x, int y, int w, int h, int r, uint32_t color);
// Nested rounded rects, outermost first, then the fill - the OPTION screen's
// window frames (the app's drawLayeredBox). Returns the frame's total width.
int pd_layered_box(struct pd_canvas* c, int x, int y, int w, int h, int r,
                   const struct pd_layer* layers, int n, uint32_t fill);
// A companion window's edge (the app's WindowFrame): [layers] as rings round the whole canvas, corners rounded by [r], the
// pixels past them made see-through (alpha 0) and the rest opaque (alpha 0xFF), for a host that blends it over the game.
// [w] x [h] pixels of [src] from (sx, sy) to (dx, dy) in [dst], as they are (no clip, no blend; the caller keeps them inside).
void pd_canvas_copy(struct pd_canvas* dst, int dx, int dy, const struct pd_canvas* src, int sx, int sy, int w, int h);
void pd_window_edge(struct pd_canvas* c, const struct pd_layer* layers, int n, int r);

// HeartGold's button face (the app's drawTwoTone): [top] down to just under half way, two lines of [line] stepping between
// the colours, then [low]; in pd_round_rect's shape.
void pd_two_tone(struct pd_canvas* c, int x, int y, int w, int h, int r, uint32_t top, uint32_t low, int line);
// pd_layered_box with a two-tone face (drawLayeredBox(twoTone = true)); [low] 0 = pd_two_tone_low(fill).
int pd_layered_two_tone(struct pd_canvas* c, int x, int y, int w, int h, int r,
                        const struct pd_layer* layers, int n, uint32_t fill, uint32_t low);
// A window-coloured button's lower colour (twoToneLow): [fill] a step toward slate.
uint32_t pd_two_tone_low(uint32_t fill);
// a toward b by k / 256, per channel (alpha included).
uint32_t pd_mix(uint32_t a, uint32_t b, int k256);
// The Android Companion's soft two-tone button face inside a layered frame.
void pd_button_box(struct pd_canvas* c, int x, int y, int w, int h, int r,
                   const struct pd_layer* layers, int n, uint32_t fill);

// [k] / 256 of [color] over [dst], as a smoothed letter's edge: see text_blend in pd_canvas.c for the overlays' see-through canvas.
uint32_t pd_blend(uint32_t dst, uint32_t color, int k);

// GBA text: the shadow one pixel right, down and diagonally, then the glyphs.
// shadow 0xFF000000 (PD_NO_SHADOW) = none. Returns the advance in pixels.
#define PD_NO_SHADOW 0xFF000000u
// FONT SIZE in percent (pd_modern_apply sets it from the settings): pd_text and its measures on a finer canvas.
void pd_text_size_set(int percent);
int pd_text_size(void);
int pd_text(struct pd_canvas* c, int x, int y, const char* utf8, uint32_t color, uint32_t shadow);
// Each font pixel `scale` canvas pixels square, the shadow one font pixel down and right.
// Smaller than the font ([num] / [den] < 1) and smoothed; its width.
int pd_text_mini(struct pd_canvas* c, int x, int y, const char* utf8, uint32_t color, uint32_t shadow, int num, int den);
int pd_text_mini_width(const char* utf8, int num, int den);
int pd_text_scaled(struct pd_canvas* c, int x, int y, const char* utf8, uint32_t color, uint32_t shadow, int scale);
// Text [scale] tall with each font pixel num / den canvas pixels wide (a label narrowed to fit, not shrunk), no shadow.
int pd_text_narrow(struct pd_canvas* c, int x, int y, const char* utf8, uint32_t color, int scale, int num, int den);
// The same, every font column moved [shift] columns over (an outline's copies, on the narrowed grid).
int pd_text_narrow_shifted(struct pd_canvas* c, int x, int y, const char* utf8, uint32_t color, int scale, int num, int den,
                           int shift);
int pd_text_width(const char* utf8);
// Pixel Operator's width whatever TEXT SIZE says: pd_text_narrow's letters (times num / den).
int pd_text_width_pixel(const char* utf8);
// What pd_text_scaled draws at [scale]: the current font at 1, Pixel Operator times scale above.
int pd_text_width_scaled(const char* utf8, int scale);
// Like pd_text, cut with "..." to fit max_w.
int pd_text_fit(struct pd_canvas* c, int x, int y, int max_w, const char* utf8, uint32_t color, uint32_t shadow);
// Right-aligned at right.
void pd_text_right(struct pd_canvas* c, int right, int y, const char* utf8, uint32_t color, uint32_t shadow);
// Word-wrapped into max_w, lineH apart, at most maxLines (the last cut with
// "..."). Returns the lines drawn; with c NULL it only counts them.
int pd_text_wrap(struct pd_canvas* c, int x, int y, int max_w, int lineH, int maxLines, const char* utf8,
                 uint32_t color, uint32_t shadow);
// pd_text_wrap with each line centred in max_w (a line cut with "..." fills it).
int pd_text_wrap_centered(struct pd_canvas* c, int x, int y, int max_w, int lineH, int maxLines, const char* utf8,
                          uint32_t color, uint32_t shadow);

// Darkens everything drawn so far towards black: alpha 0-255 (the app's
// black-out overlays are 0xE6).
void pd_dim(struct pd_canvas* c, int alpha);

// A filled pixel triangle `size` px from base to tip, pointing dir
// (PD_LEFT / PD_RIGHT / PD_UP / PD_DOWN) - drawn cursors, since the font has none.
void pd_triangle(struct pd_canvas* c, int x, int y, int size, enum pd_dir dir, uint32_t color);
// The list cursor in front of a row's text (FireRed's: the text's own colour and shadow), centred on the capitals of a line
// drawn at pd_text_y([y], [h]). PD_CURSOR_W wide with the gap after it.
#define PD_CURSOR_W 9
void pd_cursor(struct pd_canvas* c, int x, int y, int h, uint32_t color, uint32_t shadow);
// A 1-bit icon: rows[i] bit j (bit 0 = left) is pixel (j, i).
void pd_bitmap(struct pd_canvas* c, int x, int y, const uint16_t* rows, int h, uint32_t color);

#endif
