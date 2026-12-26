#!/usr/bin/env python3
"""Writes linux/modern/fonts/ModernCJK-{JP,KR,SC}.otf: the letters Nunito and Atkinson Hyperlegible lack, for VIEW MODERN and
the smooth FONT TYPEs on the desktop (pd_modern_text.c). The phones have the system's own for them; a handheld has none.

Input: Noto Sans CJK's collection (NotoSansCJK-Regular.ttc, SIL Open Font License 1.1; Android's build tools carry one, in
layoutlib-runtime's data/fonts), cut to the letters a menu, a game's name or a file's name is likely to need:

    JP  kana, JIS X 0208's level 1 kanji, punctuation, full-width forms; the arrows, signs, Greek and Cyrillic too
    KR  KS X 1001's 2,350 syllables and the letters they're made of
    SC  GB2312's level 1 hanzi

and, in each, every letter of that language the menus' translations use (gen_font_cjk.needed). A Japanese kanji and a Chinese
hanzi are the same codepoint drawn differently, so each language keeps its own file. Needs fonttools.

    python3 linux/modern/gen_cjk_fonts.py NotoSansCJK-Regular.ttc
"""
import os
import sys

from fontTools import subset
from fontTools.ttLib import TTFont

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "../../3ds/tools"))
import gen_font_cjk  # noqa: E402


def rows(codec, first, last):
    """The two-byte codec's characters whose lead byte (EUC form) is in first..last."""
    out = set()
    for lead in range(first, last + 1):
        for trail in range(0xA1, 0xFF):
            try:
                out.add(ord(bytes((lead, trail)).decode(codec)))
            except UnicodeDecodeError:
                pass
    return out


SIGNS = set(range(0x2010, 0x2028)) | set(range(0x2190, 0x219A)) | set(map(ord, "½¼¾№℃♂♀★☆♪♥♦●○◎■□▲△▼▽◀▶◆◇→←↑↓×÷±≠≤≥∞…•·"))
CJK = set(range(0x3000, 0x3040)) | set(range(0xFF01, 0xFFA0)) | set(range(0xFFE0, 0xFFE7))
SETS = {
    "JP": (0, "ja", SIGNS | CJK | set(range(0x3041, 0x3100)) | set(range(0x0391, 0x0460)) | rows("euc_jp", 0xB0, 0xCF)),
    "KR": (1, "ko", CJK | set(range(0x3131, 0x3190)) | rows("euc_kr", 0xB0, 0xC8)),
    "SC": (2, "zh", CJK | rows("gb2312", 0xB0, 0xD7)),
}


def main():
    needed = gen_font_cjk.needed()
    os.makedirs(os.path.join(HERE, "fonts"), exist_ok=True)
    for name, (index, lang, codes) in SETS.items():
        font = TTFont(sys.argv[1], fontNumber=index)
        wanted = codes | {ord(c) for c in needed[lang]}
        options = subset.Options()
        options.layout_features = []
        options.hinting = False
        options.desubroutinize = False
        options.name_IDs = [0, 1, 2, 3, 4, 5, 6, 13, 14]
        options.notdef_outline = False
        options.drop_tables += ["BASE", "GDEF", "GPOS", "GSUB", "VORG", "vhea", "vmtx", "DSIG"]
        s = subset.Subsetter(options)
        s.populate(unicodes=wanted)
        s.subset(font)
        for rec in font["name"].names: # a changed copy, under a name of its own
            if rec.nameID in (1, 4):
                rec.string = "PokeDaisy Modern CJK " + name
            elif rec.nameID in (3, 6):
                rec.string = "PokeDaisyModernCJK-" + name
        out = os.path.join(HERE, "fonts", f"ModernCJK-{name}.otf")
        font.save(out)
        have = set(font.getBestCmap())
        gaps = {c for c in map(ord, needed[lang]) if c not in have}
        print(f"{os.path.relpath(out)}: {len(have)} letters, {os.path.getsize(out) // 1024} KB" + (f", lacks {''.join(map(chr, gaps))}" if gaps else ""))


main()
