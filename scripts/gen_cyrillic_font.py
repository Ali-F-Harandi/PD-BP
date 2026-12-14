#!/usr/bin/env python3
"""Builds assets/fonts/GalmuriCYR.ttf, the Cyrillic fallback behind Pixel Operator (after PixelMplusJP, GalmuriKO, PixelCJK).

Input: Galmuri9.ttf from https://github.com/quiple/galmuri (2.40.3, the same file scripts/gen_ko_font.py reads; SIL Open
Font License 1.1 with no reserved font name, already beside the output as LICENSE-Galmuri.txt).

Galmuri9 draws on a pixel of 100 units (unitsPerEm 1000), baseline at 0, and its capitals (Latin and Cyrillic alike) are
9 pixels tall: Pixel Operator's capital height, on its own 100-unit pixel at unitsPerEm 1600. Re-declaring this font's
em as 1600 (scale 1, outlines untouched) puts both on the same pixel grid, so a Cyrillic capital comes out exactly as tall
as the Latin one beside it and crisp at every whole GbaTextMetrics scale, like the Korean and Japanese fallbacks. Its
lowercase stays Galmuri's own (6 pixels, a pixel under Pixel Operator's).

Galmuri's letters start at x 0 with one pixel of space after them; Pixel Operator's have a pixel on each side. Every glyph
is moved a pixel right and widened by one, so Cyrillic is spaced like the Latin text it sits in (a Russian name between
Pixel Operator's digits and punctuation). Line metrics come from Pixel Operator so a line holding Cyrillic is no taller.
Only the Cyrillic block (U+0400-04FF, the 98 letters Galmuri9 has there) is kept. Needs fonttools.

    python3 scripts/gen_cyrillic_font.py Galmuri9.ttf
"""
import sys
from pathlib import Path

from fontTools import subset
from fontTools.pens.boundsPen import BoundsPen
from fontTools.pens.transformPen import TransformPen
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.ttLib import TTFont

ROOT = Path(__file__).resolve().parent.parent
FONTS = ROOT / "app/src/main/assets/fonts"
OUT = FONTS / "GalmuriCYR.ttf"
FAMILY = "PokeDaisy Galmuri CYR"
PIXEL = 100  # one font pixel, in both fonts' units

src, ref = TTFont(sys.argv[1]), TTFont(FONTS / "PixelOperator.ttf")
assert src["head"].unitsPerEm == 1000 and ref["head"].unitsPerEm == 1600


def cap_height(font):
    glyphs = font.getGlyphSet()
    pen = BoundsPen(glyphs)
    glyphs[font.getBestCmap()[ord("H")]].draw(pen)
    return pen.bounds[3]


# Both draw 9-pixel capitals on a 100-unit pixel: the scale onto Pixel Operator's grid is 1 (only the em changes).
assert cap_height(src) == cap_height(ref) == 9 * PIXEL, (cap_height(src), cap_height(ref))

CYRILLIC = (0x0400, 0x04FF)
keep = [c for c in src.getBestCmap() if CYRILLIC[0] <= c <= CYRILLIC[1]]
sub = subset.Subsetter(subset.Options(name_IDs=["*"], name_languages=["*"], notdef_outline=True, layout_features=["*"]))
sub.populate(unicodes=keep)
sub.subset(src)

# A pixel of space before each glyph, as Pixel Operator has.
glyf, hmtx, glyphs = src["glyf"], src["hmtx"], src.getGlyphSet()
for name in src.getGlyphOrder():
    width, lsb = hmtx[name]
    if glyf[name].numberOfContours != 0:
        pen = TTGlyphPen(glyphs)
        glyphs[name].draw(TransformPen(pen, (1, 0, 0, 1, PIXEL, 0)))
        glyf[name] = pen.glyph()
        glyf[name].recalcBounds(glyf)
        lsb = glyf[name].xMin
    hmtx[name] = (width + PIXEL, lsb)

src["head"].unitsPerEm = ref["head"].unitsPerEm
src["hhea"].ascent, src["hhea"].descent, src["hhea"].lineGap = ref["hhea"].ascent, ref["hhea"].descent, ref["hhea"].lineGap
o, r = src["OS/2"], ref["OS/2"]
o.sTypoAscender, o.sTypoDescender, o.sTypoLineGap = r.sTypoAscender, r.sTypoDescender, r.sTypoLineGap
o.usWinAscent, o.usWinDescent = r.usWinAscent, r.usWinDescent
# A modified copy gets its own name (the OFL asks that it not pass for the original).
for rec in src["name"].names:
    if rec.nameID in (1, 4, 16):
        rec.string = FAMILY
    elif rec.nameID == 6:
        rec.string = FAMILY.replace(" ", "") + "-Regular"
src.save(OUT)
print("wrote", OUT, len(keep), "characters,", OUT.stat().st_size, "bytes")
