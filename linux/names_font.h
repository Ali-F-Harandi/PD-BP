#ifndef PD_NAMES_FONT_H
#define PD_NAMES_FONT_H
#include "pd_font.h"
#ifdef __cplusplus
extern "C" {
#endif

/* The letters a Japanese or Korean DS game writes its names in and Pixel Operator lacks (gen_names_font.py), sorted by
 * codepoint, for pd_font_names_set. The DS cores and the hosts beside them each set it: both draw the game's names. */
extern const struct pd_glyph pd_names_font[];
extern const int pd_names_font_count;

#ifdef __cplusplus
}
#endif
#endif
