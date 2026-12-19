#!/usr/bin/env python3
"""Builds the site's pixel bold faces (Base.astro's font-weight 700 @font-faces): public/fonts/PixelOperator-Bold-site.ttf,
PixelMplusJP-site-Bold.ttf and GalmuriKO-site-Bold.ttf, from the regular files beside them.

Pixel bold is the app's Gen 1 bold: each glyph again, one font pixel (1/16 em, 100 of the fonts' 1600 units) to the
right. The site used to draw that second copy as a text-shadow, but two copies meeting at an edge that falls between
device pixels each paint it half (Chrome at 100% on a Retina screen, a window an odd number of pixels wide), and
the two halves add up to a dim line down the middle of every stem. Here the glyph and its shifted copy are merged into
one outline, so the browser fills each edge once. Advances are kept: the bold copy reaches a font pixel into the
letter spacing, as the shadow did.

Rerun after gen_site_jp_font.py / gen_site_ko_font.py (test/i18n.test.js fails while a bold file lacks a character
its regular one has). Needs fonttools and skia-pathops.

    python3 website/scripts/gen_site_bold_fonts.py
"""
from pathlib import Path

import pathops
from fontTools.pens.transformPen import TransformPen
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.ttLib import TTFont

FONTS = Path(__file__).resolve().parent.parent / "public/fonts"
PAIRS = [
    ("PixelOperator.ttf", "PixelOperator-Bold-site.ttf"),
    ("PixelMplusJP-site.ttf", "PixelMplusJP-site-Bold.ttf"),
    ("GalmuriKO-site.ttf", "GalmuriKO-site-Bold.ttf"),
]


def outline(glyph_set, name, dx=0):
    path = pathops.Path()
    pen = path.getPen(glyphSet=glyph_set)
    glyph_set[name].draw(TransformPen(pen, (1, 0, 0, 1, dx, 0)) if dx else pen)
    return path


def embolden(src, dst):
    font = TTFont(src)
    upm = font["head"].unitsPerEm
    pixel = upm // 16
    glyph_set = font.getGlyphSet()
    glyf = font["glyf"]
    for name in font.getGlyphOrder():
        base = outline(glyph_set, name)
        if not list(base.segments):
            continue
        merged = pathops.op(base, outline(glyph_set, name, pixel), pathops.PathOp.UNION, clockwise=base.clockwise)
        pen = TTGlyphPen(None)
        merged.draw(pen)
        glyf[name] = pen.glyph()
    # Every glyph is a plain outline now (composites drawn out): recompute bounds and side bearings.
    for name in font.getGlyphOrder():
        g = glyf[name]
        g.recalcBounds(glyf)
        adv, _ = font["hmtx"][name]
        font["hmtx"][name] = (adv, getattr(g, "xMin", 0))
    font["OS/2"].usWeightClass = 700
    font["OS/2"].fsSelection = (font["OS/2"].fsSelection & ~0b1000000) | 0b100000  # BOLD, not REGULAR
    font["head"].macStyle |= 1
    names = font["name"]
    family = names.getDebugName(1)
    for rec in list(names.names):
        if rec.nameID == 2:
            names.setName("Bold", 2, rec.platformID, rec.platEncID, rec.langID)
        elif rec.nameID in (4, 6):
            full = f"{family} Bold" if rec.nameID == 4 else f"{family.replace(' ', '')}-Bold"
            names.setName(full, rec.nameID, rec.platformID, rec.platEncID, rec.langID)
    font.save(dst)
    return len(font.getBestCmap())


for regular, bold in PAIRS:
    n = embolden(FONTS / regular, FONTS / bold)
    print(f"{FONTS / bold}: {(FONTS / bold).stat().st_size // 1024} KB, {n} characters")
