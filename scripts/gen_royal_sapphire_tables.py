#!/usr/bin/env python3
"""Generates what Pokémon Royal Sapphire v1.7 names and types differently from retail
Sapphire, from the ROMs the user owns (nothing is downloaded). The app runs it as
EMERALD on Sapphire's config, with the result laid over the shared tables
(ActiveTables' `emeraldHack`, a `HackText`).

    scripts/gen_royal_sapphire_tables.py "<Pokemon Royal Sapphire (v1.7).gba>" \
        "<Pokemon - Sapphire Version (USA, Europe) (Rev 1).gba>"

The hack is retail Sapphire rev 1 edited in place (96% of its 16 MB byte for byte,
padded out to 32 MB): every table below is still at retail's address with its contents
rewritten, so each one is read at the same place in both ROMs and only the differences
are written out. gWildMonHeaders is the one table that moved (0x0839D2B4 ->
0x0859E840); it isn't a name table, so it lives on GUIDE_TABLES_ROYAL_SAPPHIRE.

Its text is retail's capitals, so the names are title-cased like the shared tables
(`gameCase()` puts them back in capitals on screen) rather than written as the ROM has
them - the same choice Ash Gray's tables make.

What it changes, and so what this writes:
  - 4 species slots (Sapphire's internal ids), 16 map section names, 1 item name;
  - 17 species' types, 3 gender ratios, 1 growth rate (gBaseStats);
  - the moves it renamed, re-typed or re-powered, and every move's effect, accuracy,
    PP, effect chance and priority (gBattleMoves), which it rebalanced throughout.
Its type chart, type names, ability names, species-to-national table and regional order
are retail's byte for byte (asserted below), so none of those are written.
"""
import hashlib
import os
import struct
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_emerald_lang_tables import CHARS, LINE_BREAKS  # noqa: E402

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "shared", "src", "commonMain", "kotlin",
                   "com", "pokedaisy", "app", "companion", "data", "RoyalSapphireGen.kt")
EFFECTS_KT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "shared", "src", "commonMain", "kotlin",
                          "com", "pokedaisy", "app", "companion", "data", "MoveStatsGen.kt")

SAPPHIRE_REV1_SHA1 = "4722efb8cd45772ca32555b98fd3b9719f8e60a9"
ROYAL_SAPPHIRE_V1_7_SHA1 = "c4e74c4adbf161bc1f8584298f0030fe5fa81f1d"
B = 0x08000000
SPECIES, MOVES, ITEMS, SECTIONS = 412, 355, 377, 88

# Retail Sapphire rev 1's tables (pret/pokeruby's `sapphire_rev1` build is the cart byte for byte).
# gSpeciesNames / gMoveNames / gItems were found by content (BULBASAUR at species 1, POUND at move 1,
# MASTER BALL at item 1 with its own itemId); gBaseStats / gBattleMoves / gTypeEffectiveness /
# gNatureNamePointers / gRegionMapEntries / gTypeNames by shape against those; gBaseStats is also what
# POKEDEX_SAPPHIRE.speciesInfo and gItems what the config's itemDescs.base already name.
T = dict(
    species_names=0x081F7114,
    move_names=0x081F82C8,
    base_stats=0x081FEBC0,
    battle_moves=0x081FB0D4,
    items=0x083C55DC,
    natures=0x083C107C,
    map_entries=0x083E743C,   # gRegionMapEntries: {u8 x, y, width, height; const u8 *name}
    type_names=0x081F9818,
    type_chart=0x081F96C8,
    species_to_national=0x081FC4BE,
    regional_order=0x081FC7F4,
)
CH = dict(CHARS)


def u8(d, a):
    return d[a - B]


def u16(d, a):
    return struct.unpack_from("<H", d, a - B)[0]


def u32(d, a):
    return struct.unpack_from("<I", d, a - B)[0]


def s8(d, a):
    return struct.unpack_from("<b", d, a - B)[0]


def text(d, a, maxlen):
    """A Gen 3 string up to its 0xFF, or None when it is empty or holds a byte we don't draw."""
    out, skip = [], 0
    for b in d[a - B:a - B + maxlen]:
        if skip:
            skip -= 1
            continue
        if b == 0xFF:
            break
        if b == 0xFD:   # a placeholder ({PLAYER}, ...) and its id
            skip = 1
            continue
        if b == 0xFC:   # an extended control code (the map names' line break) and its argument
            skip = 2
            out.append(" ")
            continue
        if b in LINE_BREAKS:
            out.append(" ")
            continue
        if b not in CH:
            return None
        out.append(CH[b])
    s = " ".join("".join(out).split())
    return s if s and set(s) not in ({"?"}, {"-"}) else None


def title(s):
    """The shared tables' casing: "SCORCHED CAVE" -> "Scorched Cave", "MR. MIME" -> "Mr. Mime"."""
    out, start = [], True
    for c in s:
        out.append(c.upper() if start else c.lower())
        start = not c.isalpha() and c not in "‘’'é"
    return "".join(out)


def kstr(s):
    return '"' + s.replace("\\", "\\\\").replace('"', '\\"').replace("$", "\\$") + '"'


def effect_names():
    """vanillaMoveEffectNames, from the app's own MoveStatsGen.kt (the hack keeps retail's effect ids)."""
    src = open(EFFECTS_KT, encoding="utf-8").read()
    blk = src[src.index("val vanillaMoveEffectNames"):]
    blk = blk[:blk.index(")")]
    return [m for m in __import__("re").findall(r'"([^"]*)"', blk)]


def read(d):
    """Every table this writes, read at retail's addresses (the hack repointed none of them)."""
    sp, ty, gender, growth = {}, {}, {}, {}
    for i in range(1, SPECIES):
        sp[i] = text(d, T["species_names"] + 11 * i, 11)
        b = T["base_stats"] + 28 * i
        ty[i] = (u8(d, b + 6), u8(d, b + 7))
        gender[i] = u8(d, b + 0x10)
        growth[i] = u8(d, b + 0x13)
    mv, stats = {}, {}
    for i in range(1, MOVES):
        a = T["battle_moves"] + 12 * i
        n = text(d, T["move_names"] + 13 * i, 13)
        mv[i] = (n, u8(d, a + 2), u8(d, a + 1)) if n else None
        stats[i] = (u8(d, a), u8(d, a + 3), u8(d, a + 4), u8(d, a + 5), s8(d, a + 7))
    it = {}
    for slot in range(1, ITEMS):
        a = T["items"] + 44 * slot
        n = text(d, a, 14)
        it[slot] = n if n and u16(d, a + 14) == slot else None
    ms = {}
    for i in range(SECTIONS):
        p = u32(d, T["map_entries"] + 8 * i + 4)
        ms[i] = text(d, p, 30) if B <= p < B + len(d) else None
    return dict(species=sp, types=ty, gender=gender, growth=growth, moves=mv, stats=stats, items=it, mapsecs=ms)


def diff(a, b):
    """What b names differently, leaving out what it doesn't name at all (a's stays)."""
    return {k: v for k, v in b.items() if v is not None and a.get(k) != v}


def main():
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    rs, sa = (open(p, "rb").read() for p in sys.argv[1:])
    if hashlib.sha1(sa).hexdigest() != SAPPHIRE_REV1_SHA1:
        sys.exit(f"the second ROM isn't retail Sapphire rev 1 (sha1 {SAPPHIRE_REV1_SHA1[:8]}...)")
    if hashlib.sha1(rs).hexdigest() != ROYAL_SAPPHIRE_V1_7_SHA1:
        sys.exit(f"the first ROM isn't Royal Sapphire v1.7 (sha1 {ROYAL_SAPPHIRE_V1_7_SHA1[:8]}...)")
    assert rs[0xAC:0xB0] == b"AXPE" and rs[0xBC] == 1 and len(rs) == 32 << 20, "not a 32 MB AXPE rev 1"

    base, hack = read(sa), read(rs)
    # What the hack leaves alone, so that nothing below has to carry it.
    for name, a, n in (("gTypeEffectiveness", T["type_chart"], 336),
                       ("gTypeNames", T["type_names"], 18 * 7),
                       ("gSpeciesToNational", T["species_to_national"], 2 * SPECIES),
                       ("gRegionalOrder", T["regional_order"], 2 * SPECIES)):
        assert sa[a - B:a - B + n] == rs[a - B:a - B + n], f"{name} changed: it needs writing out too"
    assert base["mapsecs"][0] == hack["mapsecs"][0] == "LITTLEROOT TOWN", "the map entries aren't where we think"
    assert base["species"][1] == hack["species"][1] == "BULBASAUR", "gSpeciesNames isn't where we think"
    assert base["moves"][1][0] == hack["moves"][1][0] == "POUND", "gMoveNames isn't where we think"
    assert base["items"][1] == hack["items"][1] == "MASTER BALL", "gItems isn't where we think"
    # The hack's own values. Names are title-cased for the shared tables; the rest are plain numbers.
    species = {i: title(n) for i, n in diff(base["species"], hack["species"]).items()}
    items = {i: title(n) for i, n in diff(base["items"], hack["items"]).items()}
    mapsecs = {i: title(n) for i, n in diff(base["mapsecs"], hack["mapsecs"]).items()}
    types = diff(base["types"], hack["types"])
    moves = diff(base["moves"], hack["moves"])
    effects = effect_names()
    assert max(e for e, *_ in hack["stats"].values()) < len(effects), "an effect id past vanillaMoveEffectNames"

    out = [
        "package com.pokedaisy.app.companion.data\n\n",
        "// GENERATED by scripts/gen_royal_sapphire_tables.py from the Pokemon Royal Sapphire v1.7 ROM\n"
        f"// (sha1 {ROYAL_SAPPHIRE_V1_7_SHA1[:8]}...) against retail Sapphire rev 1 - do not hand-edit. What it names,\n"
        "// types and balances differently, by Sapphire's own ids (ActiveTables' emeraldHack).\n\n",
        "internal val hackTextRoyalSapphire: HackText by lazy {\n    HackText(\n",
        "        // The species slots it reused.\n        species = mapOf(\n",
        "".join(f"            {i} to {kstr(n)},\n" for i, n in sorted(species.items())),
        "        ),\n        // What it types differently from retail Sapphire.\n        types = mapOf(\n",
        "".join(f"            {i} to SpeciesTypes({a}, {b}),\n" for i, (a, b) in sorted(types.items())),
        "        ),\n        // The moves it renamed, re-typed or re-powered (name, type, power).\n        moves = mapOf(\n",
        "".join(f"            {i} to MoveInfo({kstr(title(n))}, {tp}, {p}),\n" for i, (n, tp, p) in sorted(moves.items())),
        "        ),\n        items = mapOf(\n",
        "".join(f"            {i} to {kstr(n)},\n" for i, n in sorted(items.items())),
        "        ),\n        // The places it renamed (its routes carry names, not numbers).\n        mapSecs = mapOf(\n",
        "".join(f"            {i} to {kstr(n)},\n" for i, n in sorted(mapsecs.items())),
        "        ),\n        genderRatios = intArrayOf(\n            ",
        ", ".join(str(hack["gender"].get(i, 0)) for i in range(SPECIES)),
        ",\n        ),\n        growthRates = byteArrayOf(\n            ",
        ", ".join(str(hack["growth"].get(i, 0)) for i in range(SPECIES)),
        ",\n        ),\n",
        "        // gBattleMoves' effect, accuracy, PP, effect chance and priority: it rebalanced these throughout,\n"
        "        // so every move is written out (index = move id, 0 is the padding entry).\n",
        "        moveStats = listOf(\n",
        "".join("            MoveStats({}, {}, {}, {}, {}),\n".format(
            kstr(effects[e]), acc, pp, chance, prio)
            for e, acc, pp, chance, prio in (hack["stats"].get(i) or (0, 0, 0, 0, 0) for i in range(MOVES))),
        "        ),\n    )\n}\n",
    ]
    with open(OUT, "w", encoding="utf-8") as f:
        f.write("".join(out))
    print(f"wrote {os.path.relpath(OUT)}: {len(species)} species, {len(types)} re-typed, {len(moves)} moves, "
          f"{len(items)} items, {len(mapsecs)} places")
    print("  species:", ", ".join(f"{i} {base['species'][i]}->{n}" for i, n in sorted(species.items())))
    print("  places :", ", ".join(sorted(mapsecs.values()))[:160])
    print(f"  gender ratios differ for {sum(1 for i in hack['gender'] if base['gender'][i] != hack['gender'][i])}, "
          f"growth rates for {sum(1 for i in hack['growth'] if base['growth'][i] != hack['growth'][i])} species")


if __name__ == "__main__":
    main()
