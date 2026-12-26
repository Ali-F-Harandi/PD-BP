// GAME FONT over every other text: the game's own letters found on the finished picture, pixel for pixel, by the fonts
// in the player's ROM - so menus, health boxes, lists and popups are one job, whatever drew them, and a frame stands by itself.
#ifndef PK_TEXT_H
#define PK_TEXT_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#define PK_TEXT_RUNS 96
#define PK_TEXT_CHARS 48

/** A stretch of text: one font, one pair of colours, on one line. */
typedef struct pk_text_run {
    int16_t x, y, w;            // in the frame: its ink's left end and width, and its letters' cells' top
    int16_t right;              // how far right it may be drawn before the next thing on its line
    uint8_t capital, small, feet;   // the font's H and x, and how far under y an H's feet stand
    uint8_t count;
    uint32_t ink, shadow, paper;    // as in the frame; shadow == paper: none
    uint8_t text[PK_TEXT_CHARS];    // the game's character codes, 0 a space
} pk_text_run;

typedef struct pk_text pk_text;

/** The fonts of the GBA [rom], or NULL where none were found. The ROM isn't kept. */
pk_text* pk_text_open(const uint8_t* rom, size_t size);
void pk_text_close(pk_text* t);
int pk_text_fonts(const pk_text* t);

/** A character code the app can write ([letters]: 256 flags); the others' pictures stay as they are. */
void pk_text_letters(pk_text* t, const uint8_t* letters);

/** Finds the text on the 240 x 160 [px] ([stride] pixels a row), but in the [skip] box (x, y, w, h; NULL none). */
int pk_text_scan(pk_text* t, const uint32_t* px, int stride, const int* skip, pk_text_run* out, int max);

/** Takes the letters [pk_text_scan] last found out of [px] (the same picture, or a wider one whose pixel (dx, dy) is the frame's
 * first): each pixel gets its row's nearest one without text. */
void pk_text_erase(const pk_text* t, const uint32_t* frame, int frameStride, uint32_t* px, int stride, int w, int h, int dx, int dy);

#endif
