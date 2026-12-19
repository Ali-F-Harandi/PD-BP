// pk_pc_fit.h - where a PC fan game's picture goes on the screen, and how it gets there sharp (pk_pc.c's pcFrame).
//
// The picture keeps its shape at the largest size the view holds (Infinite Fusion's 512 x 384 on the Thor's 1920 x 1080:
// 1440 x 1080, 2.81x). A smooth stretch by 2.81 blurs every pixel's edge, so the picture is first drawn [prescale]
// times as big with hard pixels (3x: 1536 x 1152), then smoothed down the last step to its size - each pixel's edge
// blends over one screen pixel at most ("sharp bilinear"). A whole-number scale needs no second step ([exact]).
// Pure maths, no GL: native-capture/pc_probe/pc_fit_test.c checks it.
#ifndef PK_PC_FIT_H
#define PK_PC_FIT_H

typedef struct {
    int x, y, w, h;  // the picture's place in the view, in pixels from the view's bottom left
    int prescale;    // the whole-number size it's drawn at with hard pixels first (1 = straight to the view)
    int exact;       // 1: the view size is prescale times the picture: one hard-pixel draw, no smoothing
} PkPcFit;

/** [w] x [h] into [viewW] x [viewH], with [maxTex] the largest texture side the GPU takes (its prescaled copy). */
static inline PkPcFit pk_pc_fit(int w, int h, int viewW, int viewH, int maxTex) {
    PkPcFit f = {0, 0, viewW, viewH, 1, 0};
    if (w <= 0 || h <= 0 || viewW <= 0 || viewH <= 0) return f;
    // Largest size with the picture's shape: as wide as the view, else as tall.
    long outW = viewW, outH = (long) viewW * h / w;
    if (outH > viewH) {
        outH = viewH;
        outW = (long) viewH * w / h;
    }
    f.w = (int) outW;
    f.h = (int) outH;
    f.x = (viewW - f.w) / 2;
    f.y = (viewH - f.h) / 2;
    if (f.w % w == 0 && f.h % h == 0 && f.w / w == f.h / h) {
        f.prescale = f.w / w;
        f.exact = 1;
        return f;
    }
    // Up to the next whole number past the size on screen (never under it: smoothing up would blur again).
    int k = (f.w + w - 1) / w;
    while (k > 1 && (w * k > maxTex || h * k > maxTex)) k--;
    f.prescale = k < 1 ? 1 : k;
    return f;
}

/*
 * ZOOM: [level] steps past the fitted scale [fit], each to the next whole number (the Thor's 2.81 -> 3, 4), so a
 * zoomed picture keeps hard, even pixels. Level 0 is the fit itself.
 */
#define PK_PC_ZOOM_LEVELS 2

static inline double pk_pc_zoom_scale(double fit, int level) {
    if (level <= 0 || fit <= 0) return fit;
    int base = (int) fit;
    if (base < 1) base = 1;
    return (double) (base + level);
}

typedef struct {
    int sx, sy, sw, sh;  // the part of the picture shown (pixels, rows from the bottom, as the framebuffer has them)
    int dx, dy, dw, dh;  // where it goes in the view (from the bottom left; can reach past the view, which clips it)
} PkPcCrop;

/** The middle of a [w] x [h] picture at [scale] over a [viewW] x [viewH] view, filling it. */
static inline PkPcCrop pk_pc_zoom_crop(int w, int h, int viewW, int viewH, double scale) {
    PkPcCrop c;
    // Enough whole pixels to cover the view, never more than the picture has.
    int sw = (int) (viewW / scale) + 2, sh = (int) (viewH / scale) + 2;
    if (sw > w) sw = w;
    if (sh > h) sh = h;
    c.sw = sw;
    c.sh = sh;
    c.sx = (w - sw) / 2;
    c.sy = (h - sh) / 2;
    c.dw = (int) (sw * scale + 0.5);
    c.dh = (int) (sh * scale + 0.5);
    c.dx = (viewW - c.dw) / 2;
    c.dy = (viewH - c.dh) / 2;
    return c;
}

#endif
