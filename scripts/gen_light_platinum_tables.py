#!/usr/bin/env python3
"""Generates Pokémon Light Platinum's tables (Light Platinum+, WesleyFG's game with its "+" patch: an IPS over retail
Ruby rev 0, 16 MB, closed) from the ROMs the user owns (nothing is downloaded).

    scripts/gen_light_platinum_tables.py "<Pokemon Light Platinum (Light Platinum+).gba>" \
        "<Pokemon - Ruby Version (USA, Europe).gba>"

The game itself, without the "+" patch (ff84d28f..., WesleyFG's own release), is a third build: its moves, type chart
and most of its species are still retail's at retail's addresses, and its text is in capitals, so it writes only what
differs from retail Ruby (LightPlatinumOriginalGen.kt, title-cased as the shared tables are) and its own map
(MapSecDataLightPlatinumOriginal.kt, on its own picture: RomArt's LPO_REGION_*).

Two builds of the "+" patch are known, told apart by their SHA-1. The first (06efa797...) writes LightPlatinumGen.kt and
MapSecDataLightPlatinum.kt in full. The second (a4dc4641..., a later release of the patch: the same ROM tables at the
same addresses, but its routes renumbered and some places moved on the map, 20 gender ratios and one move's accuracy
changed) writes LightPlatinumBGen.kt as the differences from the first build's generated file, which it reads back
(so the first build's ROM isn't needed to regenerate the second), and MapSecDataLightPlatinumB.kt in full.

The hack is retail Ruby rev 0 edited in place: 99.5% of the code region's words are retail's, and the RAM, the save
layout and the battle globals are retail's. It runs as EMERALD on Ruby rev 0's config (`port_axve0`) with these laid
over the shared tables (ActiveTables' `emeraldHack`, a `HackText`).

What it changed, and so what this writes:
  - every species slot 1..411 renamed (its Zhery / Lauren regions' Pokémon, from every generation, in Ruby's ids), with
    their types, gender ratios and growth rates (gBaseStats, rewritten in place at retail's address);
  - the moves: gMoveNames (0x08B1EED0) and gBattleMoves (0x08B193D0) repointed and grown to 511 (the later games'
    moves from 355 on; a few names repeat: 506 FLASH, 507 BRICK BREAK ...), each move's name / type / power and its
    effect / accuracy / PP / chance / priority. Its effect ids stay within retail's 0..213;
  - gItems' names (in place: its items are Ruby's ids, mixed case);
  - gRegionMapEntries (in place: its own regions' places at Ruby's section ids, with their boxes) and the cursor grid
    (in place), for its own region map picture (RomArt's LPT_REGION_*: tiles and tilemap repointed, the palette in place),
    -> MapSecDataLightPlatinum.kt. One map holds both its regions (Zhery and Lauren).
Its type chart and type names are retail's byte for byte (asserted below), so neither is written. Its text is mixed case
("Bulbasaur", "Potion"), so every name is written as the ROM has it (`ownCase`).
"""
import hashlib
import os
import struct
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_emerald_lang_tables import CHARS, LINE_BREAKS  # noqa: E402
from gen_royal_sapphire_tables import title  # noqa: E402

DATA = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "shared", "src", "commonMain", "kotlin",
                    "com", "pokedaisy", "app", "companion", "data")
OUT = os.path.join(DATA, "LightPlatinumGen.kt")
MAP_OUT = os.path.join(DATA, "MapSecDataLightPlatinum.kt")
OUT_B = os.path.join(DATA, "LightPlatinumBGen.kt")
MAP_OUT_B = os.path.join(DATA, "MapSecDataLightPlatinumB.kt")
OUT_O = os.path.join(DATA, "LightPlatinumOriginalGen.kt")
MAP_OUT_O = os.path.join(DATA, "MapSecDataLightPlatinumOriginal.kt")
EFFECTS_KT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "shared", "src", "commonMain", "kotlin",
                          "com", "pokedaisy", "app", "companion", "data", "MoveStatsGen.kt")

RUBY_REV0_SHA1 = "f28b6ffc97847e94a6c21a63cacf633ee5c8df1e"
LIGHT_PLATINUM_PLUS_UNVERSIONED_SHA1 = "06efa7979977e0020f38787b62077d1e4e2a7cfc"
LIGHT_PLATINUM_PLUS_B_UNVERSIONED_SHA1 = "a4dc4641d54b41bda3a89b6180a3d2cb86b3f24e"   # the second build
LIGHT_PLATINUM_UNVERSIONED_SHA1 = "ff84d28fd4facb4f137d5ab96864bbd6e238cbe2"   # the game without the "+" patch
B = 0x08000000
SPECIES, ITEMS, SECTIONS = 412, 349, 88
HACK_MOVES = 512           # 1..511; 512 on is gMoveDescriptions' text read as names

# Retail Ruby rev 0's tables (rev 1's from pret/pokeruby, 0x58 on for the .rodata after the code it grew by; gItems and
# gRegionMapEntries sit 0x1C before rev 1's). Each is checked by content below.
T = dict(
    species_names=0x081F716C,
    move_names=0x081F8320,
    base_stats=0x081FEC18,
    battle_moves=0x081FB12C,
    items=0x083C5564,
    map_entries=0x083E73C4,   # gRegionMapEntries: {u8 x, y, width, height; const u8 *name}
    map_layout=0x083E6E50,    # the cursor grid [15][28], MAPSEC_NONE (0x58) where nothing is
    type_names=0x081F9870,
    type_chart=0x081F9720,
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
            skip = 1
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


def kstr(s):
    return '"' + s.replace("\\", "\\\\").replace('"', '\\"').replace("$", "\\$") + '"'


def effect_names():
    """vanillaMoveEffectNames, from the app's own MoveStatsGen.kt (the hack keeps retail's effect ids)."""
    src = open(EFFECTS_KT, encoding="utf-8").read()
    blk = src[src.index("val vanillaMoveEffectNames"):]
    blk = blk[:blk.index(")")]
    return [m for m in __import__("re").findall(r'"([^"]*)"', blk)]


def pooled(d, retail, addr):
    """The hack's table for retail's [addr]: the word at the literal pools that load it in retail (most agree)."""
    sites = [i for i in range(0, 0x1E8000, 4) if struct.unpack_from("<I", retail, i)[0] == addr]
    assert sites, hex(addr)
    words = [struct.unpack_from("<I", d, i)[0] for i in sites]
    words = [w for w in words if B <= w < B + len(d)]
    return max(set(words), key=words.count)


def read(d, t, moves, ids):
    sp, ty, gender, growth = {}, {}, {}, {}
    for i in range(1, SPECIES):
        sp[i] = text(d, t["species_names"] + 11 * i, 11)
        b = t["base_stats"] + 28 * i
        ty[i] = (u8(d, b + 6), u8(d, b + 7))
        gender[i] = u8(d, b + 0x10)
        growth[i] = u8(d, b + 0x13)
    mv, stats = {}, {}
    for i in range(1, moves):
        a = t["battle_moves"] + 12 * i
        n = text(d, t["move_names"] + 13 * i, 13)
        mv[i] = (n, u8(d, a + 2), u8(d, a + 1)) if n else None
        stats[i] = (u8(d, a), u8(d, a + 3), u8(d, a + 4), u8(d, a + 5), s8(d, a + 7))
    it = {}
    for slot in range(1, ITEMS):
        a = t["items"] + 44 * slot
        n = text(d, a, 14)
        # By retail's itemId: the hack's DeepSeaToot (192) runs its name over its own id.
        it[slot] = n if n and u16(ids, a + 14) == slot else None
    ms = {}
    for i in range(SECTIONS):
        p = u32(d, t["map_entries"] + 8 * i + 4)
        ms[i] = text(d, p, 30) if B <= p < B + len(d) else None
    return dict(species=sp, types=ty, gender=gender, growth=growth, moves=mv, stats=stats, items=it, mapsecs=ms)


def main():
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    lp, ru = (open(p, "rb").read() for p in sys.argv[1:])
    if hashlib.sha1(ru).hexdigest() != RUBY_REV0_SHA1:
        sys.exit(f"the second ROM isn't retail Ruby rev 0 (sha1 {RUBY_REV0_SHA1[:8]}...)")
    sha = hashlib.sha1(lp).hexdigest()
    if sha == LIGHT_PLATINUM_UNVERSIONED_SHA1:
        return write_original(lp, ru)
    if sha not in (LIGHT_PLATINUM_PLUS_UNVERSIONED_SHA1, LIGHT_PLATINUM_PLUS_B_UNVERSIONED_SHA1):
        sys.exit(f"the first ROM isn't Light Platinum (sha1 {LIGHT_PLATINUM_UNVERSIONED_SHA1[:8]}...) or Light Platinum+ (sha1 {LIGHT_PLATINUM_PLUS_UNVERSIONED_SHA1[:8]}... or "
                 f"{LIGHT_PLATINUM_PLUS_B_UNVERSIONED_SHA1[:8]}...)")
    second = sha == LIGHT_PLATINUM_PLUS_B_UNVERSIONED_SHA1
    assert lp[0xAC:0xB0] == b"AXVE" and lp[0xBC] == 0 and len(lp) == 16 << 20, "not a 16 MB AXVE rev 0"

    # Follow each table through retail's literal pools: only the moves moved.
    ht = {k: pooled(lp, ru, v) for k, v in T.items() if k not in ("map_entries", "map_layout", "type_chart", "type_names")}
    ht.update({k: T[k] for k in ("map_entries", "map_layout", "type_chart", "type_names")})
    moved = {k for k in ht if ht[k] != T[k]}
    assert moved == {"move_names", "battle_moves"}, f"other tables moved: {moved}"
    for name, a, n in (("gTypeEffectiveness", T["type_chart"], 336), ("gTypeNames", T["type_names"], 18 * 7)):
        assert ru[a - B:a - B + n] == lp[a - B:a - B + n], f"{name} changed: it needs writing out too"

    base, hack = read(ru, T, 355, ru), read(lp, ht, HACK_MOVES, ru)
    assert base["species"][1] == "BULBASAUR" and hack["species"][1] == "Bulbasaur", "gSpeciesNames isn't where we think"
    assert hack["species"][13] == "Venipede" and hack["species"][411] is not None
    assert base["moves"][1][0] == "POUND" and hack["moves"][1][0] == "Pound", "gMoveNames isn't where we think"
    assert hack["moves"][355][0] == "Roost" and hack["moves"][511][0] == "Psystruction"
    assert base["items"][1] == "MASTER BALL" and hack["items"][1] == "Master Ball", "gItems isn't where we think"
    assert base["mapsecs"][0] == "LITTLEROOT TOWN" and hack["mapsecs"][0] == "Yellow Town", "the map entries moved"
    effects = effect_names()
    assert max(e for e, *_ in hack["stats"].values()) < len(effects), "an effect id past vanillaMoveEffectNames"

    species = {i: n for i, n in hack["species"].items() if n}
    moves = {i: v for i, v in hack["moves"].items() if v}
    items = {i: n for i, n in hack["items"].items() if n}
    mapsecs = {i: n for i, n in hack["mapsecs"].items() if n}
    types = {i: v for i, v in hack["types"].items() if base["types"].get(i) != v}
    gender = [hack["gender"].get(i, 0) for i in range(SPECIES)]
    growth = [hack["growth"].get(i, 0) for i in range(SPECIES)]
    stats = [hack["stats"].get(i) or (0, 0, 0, 0, 0) for i in range(HACK_MOVES)]
    stat_lines = ["MoveStats({}, {}, {}, {}, {})".format(kstr(effects[e]), acc, pp, chance, prio)
                  for e, acc, pp, chance, prio in stats]

    if second:
        write_second(species, types, moves, items, mapsecs, gender, growth, stat_lines)
        write_map(lp, mapsecs, MAP_OUT_B, "LightPlatinumB", sha)
        return

    out = [
        "package com.pokedaisy.app.companion.data\n\n",
        "// GENERATED by scripts/gen_light_platinum_tables.py from the Pokemon Light Platinum+ ROM\n"
        f"// (sha1 {LIGHT_PLATINUM_PLUS_UNVERSIONED_SHA1[:8]}...) against retail Ruby rev 0 - do not hand-edit. Its names as the ROM\n"
        "// has them (mixed case), by Ruby's own ids (ActiveTables' emeraldHack).\n\n",
        "internal val hackTextLightPlatinum: HackText by lazy {\n    HackText(\n",
        "        // Every species slot, renamed.\n        species = mapOf(\n",
        "".join(f"            {i} to {kstr(n)},\n" for i, n in sorted(species.items())),
        "        ),\n        // What it types differently from retail Ruby.\n        types = mapOf(\n",
        "".join(f"            {i} to SpeciesTypes({a}, {b}),\n" for i, (a, b) in sorted(types.items())),
        "        ),\n        // Its moves, to 511 (name, type, power).\n        moves = mapOf(\n",
        "".join(f"            {i} to MoveInfo({kstr(n)}, {tp}, {p}),\n" for i, (n, tp, p) in sorted(moves.items())),
        "        ),\n        items = mapOf(\n",
        "".join(f"            {i} to {kstr(n)},\n" for i, n in sorted(items.items())),
        "        ),\n        // Its places, at Ruby's section ids.\n        mapSecs = mapOf(\n",
        "".join(f"            {i} to {kstr(n)},\n" for i, n in sorted(mapsecs.items())),
        "        ),\n        genderRatios = intArrayOf(\n            ",
        ", ".join(str(hack["gender"].get(i, 0)) for i in range(SPECIES)),
        ",\n        ),\n        ownCase = true,\n        growthRates = byteArrayOf(\n            ",
        ", ".join(str(hack["growth"].get(i, 0)) for i in range(SPECIES)),
        ",\n        ),\n",
        "        // gBattleMoves' effect, accuracy, PP, effect chance and priority, every move (index = move id, 0 the padding).\n",
        "        moveStats = listOf(\n",
        "".join("            MoveStats({}, {}, {}, {}, {}),\n".format(
            kstr(effects[e]), acc, pp, chance, prio)
            for e, acc, pp, chance, prio in (hack["stats"].get(i) or (0, 0, 0, 0, 0) for i in range(HACK_MOVES))),
        "        ),\n    )\n}\n",
    ]
    with open(OUT, "w", encoding="utf-8") as f:
        f.write("".join(out))
    write_map(lp, mapsecs, MAP_OUT, "LightPlatinum", sha)
    print(f"wrote {os.path.relpath(OUT)}: {len(species)} species, {len(types)} re-typed, {len(moves)} moves, "
          f"{len(items)} items, {len(mapsecs)} places")


GRID_W, GRID_H, GRID_X, GRID_Y, MAPSEC_NONE = 28, 15, 1, 2, 0x58   # retail's grid, placed on the screen as retail's


def first_build():
    """What the first build's generated LightPlatinumGen.kt holds, read back: each table the second build may share."""
    import re
    src = open(OUT, encoding="utf-8").read()

    def block(name, end=r"\n        \),"):
        m = re.search(r"\n        " + name + r" = (?:mapOf|intArrayOf|byteArrayOf|listOf)\((.*?)" + end, src, re.S)
        assert m, name
        return m.group(1)

    def strmap(name):
        return {int(k): unk(v) for k, v in re.findall(r'(\d+) to "((?:[^"\\]|\\.)*)"', block(name))}

    def unk(v):   # kstr's escapes undone
        return re.sub(r"\\(.)", r"\1", v)

    def ints(name):
        return [int(x) for x in block(name).replace("\n", " ").split(",") if x.strip()]

    return dict(
        species=strmap("species"),
        types={int(k): (int(a), int(b)) for k, a, b in re.findall(r"(\d+) to SpeciesTypes\((\d+), (\d+)\)", block("types"))},
        moves={int(k): (unk(n), int(t), int(p)) for k, n, t, p in
               re.findall(r'(\d+) to MoveInfo\("((?:[^"\\]|\\.)*)", (\d+), (\d+)\)', block("moves"))},
        items=strmap("items"),
        mapsecs=strmap("mapSecs"),
        gender=ints("genderRatios"),
        growth=ints("growthRates"),
        stats=re.findall(r"(MoveStats\([^)]*\))", block("moveStats")),
    )


def write_second(species, types, moves, items, mapsecs, gender, growth, stat_lines):
    """The second build's text, written as what differs from the first build's (LightPlatinumGen.kt)."""
    a = first_build()
    # Asserted rather than written: the second build shares them. A change here wants its own map below.
    shared = dict(species=species == a["species"], types=types == a["types"], moves=moves == a["moves"],
                  items=items == a["items"], growth=growth == a["growth"])
    assert all(shared.values()), f"the second build changed tables this doesn't write: {[k for k, v in shared.items() if not v]}"
    assert len(gender) == len(a["gender"]) and len(stat_lines) == len(a["stats"])
    g_diff = [(i, v) for i, v in enumerate(gender) if v != a["gender"][i]]
    s_diff = [(i, v) for i, v in enumerate(stat_lines) if v != a["stats"][i]]
    first = "hackTextLightPlatinum"
    out = [
        "package com.pokedaisy.app.companion.data\n\n",
        "// GENERATED by scripts/gen_light_platinum_tables.py from the second Pokemon Light Platinum+ build\n"
        f"// (sha1 {LIGHT_PLATINUM_PLUS_B_UNVERSIONED_SHA1[:8]}...) - do not hand-edit. Its species, types, moves, items and growth rates are\n"
        "// the first build's (LightPlatinumGen.kt, checked equal); its places, some gender ratios and one move's stats differ.\n\n",
        "internal val hackTextLightPlatinumB: HackText by lazy {\n    HackText(\n",
        f"        species = {first}.species,\n        types = {first}.types,\n        moves = {first}.moves,\n",
        f"        items = {first}.items,\n",
        "        // Its places, at Ruby's section ids (its routes renumbered, a few places moved).\n        mapSecs = mapOf(\n",
        "".join(f"            {i} to {kstr(n)},\n" for i, n in sorted(mapsecs.items())),
        f"        ),\n        // The first build's gender ratios, {len(g_diff)} changed.\n",
        f"        genderRatios = {first}.genderRatios!!.copyOf().also {{\n",
        "".join(f"            it[{i}] = {v}\n" for i, v in g_diff),
        "        },\n        ownCase = true,\n",
        f"        growthRates = {first}.growthRates,\n",
        f"        // The first build's move stats, {len(s_diff)} changed.\n",
        f"        moveStats = {first}.moveStats!!.toMutableList().also {{\n",
        "".join(f"            it[{i}] = {v}\n" for i, v in s_diff),
        "        },\n    )\n}\n",
    ]
    with open(OUT_B, "w", encoding="utf-8") as f:
        f.write("".join(out))
    print(f"wrote {os.path.relpath(OUT_B)}: {len(mapsecs)} places, {len(g_diff)} gender ratios and {len(s_diff)} move stats "
          "changed from the first build")


def write_original(lp, ru):
    """The game without the "+" patch: only what differs from retail Ruby rev 0."""
    keys = [k for k in T if k not in ("map_entries", "map_layout", "type_chart", "type_names")]
    assert all(pooled(lp, ru, T[k]) == T[k] for k in keys), "a table moved"
    for a, n in ((T["type_chart"], 336), (T["type_names"], 18 * 7)):
        assert ru[a - B:a - B + n] == lp[a - B:a - B + n], "its type chart or names changed"
    base, hack = read(ru, T, 355, ru), read(lp, T, 355, ru)
    assert base["moves"] == hack["moves"] and base["stats"] == hack["stats"], "its moves aren't retail's"
    assert hack["species"][16] == "STARLY" and hack["mapsecs"][0] == "YELLOW CITY"

    def diff(k):
        return {i: v for i, v in sorted(hack[k].items()) if v and v != base[k].get(i)}

    species, types, items = diff("species"), diff("types"), diff("items")
    mapsecs = {i: n for i, n in hack["mapsecs"].items() if n}
    out = [
        "package com.pokedaisy.app.companion.data\n\n",
        "// GENERATED by scripts/gen_light_platinum_tables.py from the Pokemon Light Platinum ROM\n"
        f"// (sha1 {LIGHT_PLATINUM_UNVERSIONED_SHA1[:8]}...) against retail Ruby rev 0 - do not hand-edit. What it names and types\n"
        "// differently, by Ruby's own ids (ActiveTables' emeraldHack). Its moves are retail's.\n\n",
        "internal val hackTextLightPlatinumOriginal: HackText by lazy {\n    HackText(\n",
        "        // The species slots it reused.\n        species = mapOf(\n",
        "".join(f"            {i} to {kstr(title(n))},\n" for i, n in species.items()),
        "        ),\n        // What it types differently from retail Ruby.\n        types = mapOf(\n",
        "".join(f"            {i} to SpeciesTypes({a}, {b}),\n" for i, (a, b) in types.items()),
        "        ),\n        moves = emptyMap(),\n        items = mapOf(\n",
        "".join(f"            {i} to {kstr(title(n))},\n" for i, n in items.items()),
        "        ),\n        // Its places, at Ruby's section ids.\n        mapSecs = mapOf(\n",
        "".join(f"            {i} to {kstr(title(n))},\n" for i, n in sorted(mapsecs.items())),
        "        ),\n        genderRatios = intArrayOf(\n            ",
        ", ".join(str(hack["gender"].get(i, 0)) for i in range(SPECIES)),
        ",\n        ),\n        growthRates = byteArrayOf(\n            ",
        ", ".join(str(hack["growth"].get(i, 0)) for i in range(SPECIES)),
        ",\n        ),\n    )\n}\n",
    ]
    with open(OUT_O, "w", encoding="utf-8") as f:
        f.write("".join(out))
    print(f"wrote {os.path.relpath(OUT_O)}: {len(species)} species, {len(types)} re-typed, {len(items)} items, {len(mapsecs)} places")
    write_map(lp, {i: title(n) for i, n in mapsecs.items()}, MAP_OUT_O, "LightPlatinumOriginal", LIGHT_PLATINUM_UNVERSIONED_SHA1)


def write_map(lp, names, out_path, suffix, sha):
    """Its sections' boxes and its cursor grid, on regionmap/light_platinum.png (the original's: light_platinum_original.png)."""
    a0 = T["map_layout"] - B
    grid = lp[a0:a0 + GRID_W * GRID_H]
    on_grid = set(grid) - {MAPSEC_NONE}
    assert on_grid <= set(names), sorted(on_grid - set(names))
    rows = []
    for i, n in sorted(names.items()):
        x, y, w, h = (u8(lp, T["map_entries"] + 8 * i + k) for k in range(4))
        if (x, y) != (0, 0) and w and h and x < GRID_W and y < GRID_H:
            rows.append(f"    {i} to MapSecInfo({kstr(n)}, 0, {x + GRID_X}, {y + GRID_Y}, {w}, {h}),\n")
        else:
            rows.append(f"    {i} to MapSecInfo({kstr(n)}, -1, 0, 0, 0, 0),\n")
    assert suffix == "LightPlatinumOriginal" or grid[13 * GRID_W + 3] == 0x00, "Yellow Town isn't where the grid should have it"
    # The second build draws the first's map picture (the same tiles, palette and tilemap: RomArt's LPT_REGION_*).
    picture = "light_platinum_original" if suffix == "LightPlatinumOriginal" else "light_platinum"
    images = f"val regionMapImages{suffix} = arrayOf(\"{picture}\")\n\n" if suffix != "LightPlatinumB" else ""
    game = "Light Platinum" if suffix == "LightPlatinumOriginal" else "Light Platinum+"
    with open(out_path, "w", encoding="utf-8") as f:
        f.write("package com.pokedaisy.app.companion.data\n\n"
                f"// GENERATED by scripts/gen_light_platinum_tables.py from the Pokemon {game} ROM\n"
                f"// (sha1 {sha[:8]}...) - do not hand-edit. gRegionMapEntries by mapsec id, rects in 8px\n"
                f"// tiles on regionmap/{picture}.png (RomArt rebuilds it from the ROM); region -1 = not on the map.\n"
                "// The grid is its own cursor grid (in place of retail Ruby's), for the map cursor.\n\n"
                + images +
                f"val mapSecData{suffix}: Map<Int, MapSecInfo> = mapOf(\n" + "".join(rows) + ")\n\n"
                f"internal val regionLayouts{suffix}: List<RegionLayout> = listOf(\n"
                f"    RegionLayout({GRID_X}, {GRID_Y}, {GRID_W}, {GRID_H}, 0x{MAPSEC_NONE:02X}, listOf(\n"
                f"        hexBytes(\"{grid.hex()}\"),\n"
                "    )),\n)\n")
    print(f"wrote {os.path.relpath(out_path)}: {len(rows)} sections, {len(on_grid)} on the grid")


if __name__ == "__main__":
    main()
