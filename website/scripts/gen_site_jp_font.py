#!/usr/bin/env python3
"""Builds public/fonts/PixelMplusJP-Text.ttf and PixelMplusJP-Text-Bold.ttf, the site's Japanese behind Pixel Operator (Base.astro's
'PixelMplus JP' @font-face).

The app's own PixelMplusJP.ttf (scripts/gen_jp_font.py: PixelMplus10 on Pixel Operator's pixel grid) is
1 MB of every JIS kanji; the site needs only what its Japanese uses, so this cuts it to the characters in
src/i18n/ja.json, the manual's Japanese pages (docs/manual/translations/ja) and the language picker's names, plus the kana and CJK punctuation (so a new string
rarely needs a rebuild). test/i18n.test.js fails when ja.json uses a character the file lacks: rerun this.
Both weights are drawn as Pixel Operator Text is (scripts/gen_text_fonts.py): pixels of the same size, the same strokes.
Needs fonttools.

    python3 website/scripts/gen_site_jp_font.py
"""
import json
import sys
from pathlib import Path

from fontTools import subset

SITE = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(SITE.parent / "scripts"))
from gen_text_fonts import OPERATOR, build, save  # noqa: E402

APP_FONT = SITE.parent / "app/src/main/assets/fonts/PixelMplusJP.ttf"

text = "".join(json.loads((SITE / "src/i18n/ja.json").read_text("utf-8")).values()) + "".join(
    p.read_text("utf-8") for p in sorted((SITE.parent / "docs/manual/translations/ja").glob("*.md"))
) + "日本語"
chars = {ord(c) for c in text}
chars |= set(range(0x3000, 0x3040)) | set(range(0x3040, 0x30A0)) | set(range(0x30A0, 0x3100))  # punctuation, kana
chars |= set(range(0xFF01, 0xFF5F))  # full-width forms

options = subset.Options()
options.name_IDs = ["*"]
options.notdef_outline = False          # drawn off the pixel grid
font = subset.load_font(str(APP_FONT), options)
subsetter = subset.Subsetter(options)
subsetter.populate(unicodes=sorted(chars))
subsetter.subset(font)
family = font["name"].getDebugName(1)
for bold in (False, True):
    text_font = build(font, family, OPERATOR, bold)
    for rec in font["name"].names:          # whose font it is, and its licence
        if rec.nameID in (0, 7, 8, 9, 11, 13, 14):
            text_font["name"].setName(rec.toUnicode(), rec.nameID, rec.platformID, rec.platEncID, rec.langID)
    save(text_font, SITE / "public/fonts" / ("PixelMplusJP-Text-Bold.ttf" if bold else "PixelMplusJP-Text.ttf"))
