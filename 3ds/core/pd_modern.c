#include "pd_modern.h"

#include <stddef.h>
#include <stdio.h>

#include "pd_ui.h"

const char* const PD_FONT_TYPE_NAMES[PD_FONT_TYPES] = { "PIXEL SMALL", "PIXEL", "MODERN", "SMOOTH", "SMOOTH BOLD" };
const int PD_FONT_SIZE_PERCENT[PD_FONT_SIZES] = { 60, 70, 80, 90, 100, 110, 125, 150 };
const char* const PD_FONT_SIZE_NAMES[PD_FONT_SIZES] = { "60%", "70%", "SMALL", "90%", "MEDIUM", "110%", "LARGE", "150%" };

static int size_of(const struct pd_settings* s) {
    return s->fontSize >= PD_FONT_SIZE_MIN && s->fontSize <= PD_FONT_SIZE_MAX ? s->fontSize : 100;
}

int pd_font_size_index(const struct pd_settings* s) {
    int best = 4;
    for (int i = 0; i < PD_FONT_SIZES; i++) {
        int d = PD_FONT_SIZE_PERCENT[i] - size_of(s), b = PD_FONT_SIZE_PERCENT[best] - size_of(s);
        if ((d < 0 ? -d : d) < (b < 0 ? -b : b)) best = i;
    }
    return best;
}

const char* pd_font_size_name(const struct pd_settings* s) {
    static char other[8];
    const int i = pd_font_size_index(s);
    if (PD_FONT_SIZE_PERCENT[i] == size_of(s)) return PD_FONT_SIZE_NAMES[i];
    snprintf(other, sizeof other, "%d%%", size_of(s));
    return other;
}

const struct pd_modern_ops* pd_modern;
const struct pd_smooth_ops* pd_smooth;
static const struct pd_modern_ops* shapesOf;
static const struct pd_smooth_ops* textOf;

void pd_modern_install(const struct pd_modern_ops* shapes, const struct pd_smooth_ops* text) {
    shapesOf = shapes;
    textOf = text;
    pd_modern = NULL;
    pd_smooth = NULL;
}

bool pd_modern_installed(void) { return shapesOf && textOf; }

void pd_modern_installed_ops(const struct pd_modern_ops** shapes, const struct pd_smooth_ops** text) {
    *shapes = shapesOf;
    *text = textOf;
}

static bool suspended;
void pd_modern_suspend(bool off) {
    suspended = off;
    if (off) {
        pd_modern = NULL;
        pd_smooth = NULL;
        pd_text_size_set(100);
    }
}

int pd_font_type(const struct pd_settings* s) {
    if (pd_modern_installed() && s->fontSmooth > 0 && s->fontSmooth <= PD_FONT_SMOOTH_BOLD - PD_FONT_PIXEL) return PD_FONT_PIXEL + s->fontSmooth;
    return s->fontPixel ? PD_FONT_PIXEL : PD_FONT_SMALL;
}

void pd_font_type_pick(struct pd_settings* s, int type) {
    s->fontSmooth = type > PD_FONT_PIXEL ? type - PD_FONT_PIXEL : 0;
    if (type <= PD_FONT_PIXEL) s->fontPixel = type == PD_FONT_PIXEL;
}

void pd_view_pick(struct pd_settings* s, bool modern) {
    if (s->viewModern == modern) return;
    s->viewModern = modern;
    if (modern) {
        s->fontRetro = s->fontSmooth;
        s->fontSmooth = PD_FONT_MODERN - PD_FONT_PIXEL;
    } else
        s->fontSmooth = s->fontRetro;
}

bool pd_wants_fine_canvas(const struct pd_settings* s) {
    return pd_modern_installed() && (s->viewModern || pd_font_type(s) > PD_FONT_PIXEL || size_of(s) != 100);
}

// pd_look_apply's half of VIEW and FONT TYPE.
void pd_modern_apply(const struct pd_settings* s) {
    if (!s || !pd_modern_installed()) return;
    if (suspended) {
        pd_modern = NULL;
        pd_smooth = NULL;
        pd_text_size_set(100);
        return;
    }
    pd_modern = s->viewModern ? shapesOf : NULL;
    const int type = pd_font_type(s);
    pd_smooth = type > PD_FONT_PIXEL ? textOf : NULL;
    if (pd_smooth) pd_smooth->face(type);
    pd_text_size_set(size_of(s));
    if (pd_smooth && pd_smooth->size) pd_smooth->size(size_of(s));
}
