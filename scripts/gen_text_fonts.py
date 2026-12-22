#!/usr/bin/env python3
"""Writes fonts/PixelOperatorText.ttf and fonts/PixelSmallText.ttf, each with a -Bold.ttf: the app's two pixel fonts for use
as ordinary text fonts (a page, a picture, a design tool), from the ones in app/src/main/assets/fonts.

The app's own files stay on a 16-pixel em, which the Japanese, Korean and Game Boy fonts share with them, so their capitals
are only 9/16 and 8/16 of the font size where most fonts' are about 0.71. Here both fonts' capitals are 0.711 of it, like
Roboto's, Open Sans' and Arial's. They are plain vector fonts: one drawing a letter, scaled to any size, so every size has
the same shapes and strokes (the user's call: a font pixel needn't be a whole number of screen pixels). Pixel Operator's
strokes are an eighth thicker than its font pixel (the user's call too: it read light beside other fonts).

The website draws its pixel text with Pixel Operator's two (copied to website/public/fonts), and its Japanese and Korean
with theirs made the same way: website/scripts/gen_site_jp_font.py / gen_site_ko_font.py call [build] and [save].

    python3 scripts/gen_text_fonts.py          (needs fonttools; rerun after changing either font)
"""
from collections import Counter
from pathlib import Path
from typing import NamedTuple

from fontTools.fontBuilder import FontBuilder
from fontTools.pens.recordingPen import DecomposingRecordingPen
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.ttLib import TTFont

ROOT = Path(__file__).resolve().parent.parent
PX = 100                # a font pixel in the source fonts
FINE = 16               # a font pixel is cut this fine here, to thicken strokes by part of one
UNIT = 25               # font units to such a part
CAP = 0.711             # capitals over font size in Roboto, Open Sans, Arial


class Pen(NamedTuple):
    """How a font pixel is drawn, in FINE parts of one: a box [wide] x [tall], one every [pitch] across and FINE up."""
    wide: int
    tall: int
    pitch: int = FINE
    air: int = 0        # more room beside each letter


class Style(NamedTuple):
    """Rows of a capital and of an x, the regular's pen and the bold's. A bold's strokes are half as thick again, a little
    less up than across, and its pixels further apart, so an e, an M or an 8 stays open."""
    cap_rows: int
    x_rows: int
    regular: Pen
    bold: Pen


OPERATOR = Style(9, 7, Pen(18, 18), Pen(28, 24, 18))
SMALL = Style(8, 6, Pen(16, 16), Pen(26, 22, 18, 4))
FONTS = [
    # source, output, family, style, also copied to the website
    ("PixelOperator.ttf", "PixelOperatorText", "Pixel Operator Text", OPERATOR, True),
    ("PixelSmall.ttf", "PixelSmallText", "PokeDaisy Pixel Small Text", SMALL, False),
]


def bitmap(glyph_set, name):
    """The lit (column, row) cells of a glyph drawn on the pixel grid, row 0 on the baseline."""
    pen = DecomposingRecordingPen(glyph_set)
    glyph_set[name].draw(pen)
    edges, start, last = [], None, None
    for op, args in pen.value:
        if op == "moveTo":
            start = last = args[0]
        elif op == "lineTo":
            edges.append((last, args[0]))
            last = args[0]
        elif op == "closePath":
            edges.append((last, start))
        else:
            raise SystemExit(f"{name}: {op} in a pixel font")
    winding = Counter()
    for (x0, y0), (x1, y1) in edges:
        x0, y0, x1, y1 = int(x0), int(y0), int(x1), int(y1)
        if any(v % PX for v in (x0, y0, x1, y1)) or (x0 != x1 and y0 != y1):
            raise SystemExit(f"{name}: off the pixel grid")
        if x0 == x1:
            step = 1 if y1 > y0 else -1
            for row in range(min(y0, y1) // PX, max(y0, y1) // PX):
                winding[x0 // PX, row] += step
    cells = set()
    for row in {r for _, r in winding}:
        n = 0
        cols = [c for c, r in winding if r == row]
        for c in range(min(cols), max(cols)):
            n += winding[c, row]
            if n:
                cells.add((c, row))
    return cells


def drawn(cells, pen):
    """The cells as the pen draws them, in FINE parts, standing on the baseline."""
    left = pen.air - (pen.wide - pen.pitch) // 2
    return {(c * pen.pitch + left + x, r * FINE + y) for c, r in cells for x in range(pen.wide) for y in range(pen.tall)}


def contours(cells):
    """The outlines round the lit cells as corner lists, the lit side on the right: one outline a shape, with no seams
    between its cells."""
    ways = {}
    for c, r in cells:
        for a, b, beside in (((c, r), (c, r + 1), (c - 1, r)), ((c, r + 1), (c + 1, r + 1), (c, r + 1)),
                             ((c + 1, r + 1), (c + 1, r), (c + 1, r)), ((c + 1, r), (c, r), (c, r - 1))):
            if beside not in cells:
                ways.setdefault(a, []).append(b)
    out = []
    while ways:
        start = at = min(ways)
        path, way = [], None
        while True:
            # Where two cells touch by a corner, turn right: each keeps an outline of its own.
            right = way and (at[0] + way[1], at[1] - way[0])
            to = right if right in ways[at] else ways[at][0]
            ways[at].remove(to)
            if not ways[at]:
                del ways[at]
            if (to[0] - at[0], to[1] - at[1]) != way:
                path.append(at)
            way, at = (to[0] - at[0], to[1] - at[1]), to
            if at == start:
                break
        out.append(path)
    return out


def build(src, family, style, bold):
    """The text font of [src] (a TTFont on the app's 16-pixel em): its regular, or its bold."""
    cap_rows, x_rows, regular, pen = style.cap_rows, style.x_rows, style.regular, style.bold if bold else style.regular
    glyph_set, cmap, order = src.getGlyphSet(), src.getBestCmap(), src.getGlyphOrder()
    pixels = {g: bitmap(glyph_set, g) for g in order}
    cells = {g: drawn(pixels[g], pen) for g in order}
    rows = {r for g in order for _, r in pixels[g]}
    cap, x_height = (((n - 1) * FINE + pen.tall) * UNIT for n in (cap_rows, x_rows))
    em = round(cap / CAP)
    glyf = {}
    for g in order:
        outline = TTGlyphPen(None)
        for path in contours(cells[g]):
            outline.moveTo((path[0][0] * UNIT, path[0][1] * UNIT))
            for c, r in path[1:]:
                outline.lineTo((c * UNIT, r * UNIT))
            outline.closePath()
        glyf[g] = outline.glyph()

    fb = FontBuilder(em, isTTF=True)
    fb.setupGlyphOrder(order)
    fb.setupCharacterMap(cmap)
    fb.setupGlyf(glyf)
    wide = {g: src["hmtx"][g][0] for g in order}
    fb.setupHorizontalMetrics({g: (wide[g] * pen.pitch * UNIT // PX + (pen.air * UNIT if wide[g] else 0),
                                   min((c for c, _ in cells[g]), default=0) * UNIT) for g in order})
    # A line as tall as other fonts' (about 1.2 of the size), with room for an accented capital; the bold's as the regular's.
    regular_em = round(((cap_rows - 1) * FINE + regular.tall) * UNIT / CAP)
    ascent, descent = (round(v * UNIT * em / regular_em) for v in (max(rows) * FINE + regular.tall, min(rows) * FINE))
    weight = "Bold" if bold else "Regular"
    full = f"{family} Bold" if bold else family
    fb.setupHorizontalHeader(ascent=ascent, descent=descent, lineGap=0)
    fb.setupNameTable({"familyName": family, "styleName": weight, "uniqueFontIdentifier": f"{full} 1.0",
                       "fullName": full, "psName": f"{family.replace(' ', '')}-{weight}", "version": "Version 1.000"})
    fb.setupOS2(version=4, sTypoAscender=ascent, sTypoDescender=descent, sTypoLineGap=0, usWinAscent=ascent, usWinDescent=-descent,
                sxHeight=x_height, sCapHeight=cap, usWeightClass=700 if bold else 400, fsSelection=(0x20 if bold else 0x40) | 0x80,
                achVendID="PKDY")
    fb.font["head"].macStyle = 1 if bold else 0
    fb.setupPost()
    fb.font["head"].created = fb.font["head"].modified = 3_849_984_000     # fixed, so a rerun writes the same file
    fb.font.recalcTimestamp = False
    return fb.font


def save(font, out):
    out.parent.mkdir(exist_ok=True)
    font.save(out)
    print(f"wrote {out.relative_to(ROOT)}: {len(font.getBestCmap())} characters, {out.stat().st_size // 1024} KB, "
          f"capitals {font['OS/2'].sCapHeight / font['head'].unitsPerEm:.4f} of the size")


if __name__ == "__main__":
    for source, output, family, style, on_site in FONTS:
        for bold in (False, True):
            font = build(TTFont(ROOT / "app/src/main/assets/fonts" / source), family, style, bold)
            for folder in ["fonts"] + ["website/public/fonts"] * on_site:
                save(font, ROOT / folder / (output + ("-Bold.ttf" if bold else ".ttf")))
