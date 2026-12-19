#!/usr/bin/env python3
"""Generates Pokemon Pisces' display tables from the ROM the user owns (Pebbler Platoon's Hoenn hack; no source;
nothing is downloaded).

    scripts/gen_pisces_tables.py <Pokemon Pisces (v1.5.4).gba> [--out DIR]

Writes {SpeciesNames,SpeciesTypes,GenderRatios,ItemNames,MoveData,TypeChart,MapSecData}Pisces.kt (default: the app's
data package). Item descriptions aren't written: the app reads them from the player's ROM (RomItemText,
NativeConfig.itemDescs).

Pisces is an older pokeemerald-expansion on agbcc, Super Mariomon's shape (gen_mariomon_tables.py), its tables at its
own addresses. Every address below is in the ROM's own GF header (0x08000100: names, base stats, items, moves, type
names) or a literal-pool word of the code that uses it, paired with Super Mariomon v1.5.1's code site by site:
  - gSpeciesNames: 11-byte names, 1..1468 (Gen 1-9, its own species from 906: KOMBAKYU, regional forms past 1100).
  - gBaseStats: 0x24-byte entries: types +6/+7, genderRatio +0x12, growthRate +0x15 (PIKACHU Electric 127, CLEFAIRY
    Fairy 191).
  - gMoveNames: 17-byte names, 1..1038 (the Z-moves follow at 1039); gBattleMoves 0x18-byte entries {u16 effect,
    u8 power +2, u8 type +3, accuracy, pp ...} (Pound 40 Normal, Ember 40 Fire, Earthquake 100 Ground).
  - gItems: 0x28-byte struct Item (name[14], description* +0x14, pocket +0x19), its own order: 1 Poke Ball,
    28 Potion, 472 Leftovers, 520 Oran Berry, 584 TM01; 876 items (the records stop pointing at a description).
  - gTypeNames [20][9]: vanilla's ids, Fairy 18 and its own RELIC 19 ("???" 9 unused); gTypeEffectiveness
    [20][20] u32 uq4.12 (0x1000 = 1x); its Dragon moves do 0.5x to Fairy, not 0x.
  - gRegionMapEntries {x, y, w, h, name*}, 0xD6 of them (Emerald's Hoenn ids, its own new places, Kanto's from 0x58).
    Its region map picture isn't read yet: every entry is region -1 (the MAP tab names the place).
"""
import hashlib
import os
import struct
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_mariomon_tables import text, u8, u32, is_ptr, kstr, title  # noqa: E402

OUT_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "shared", "src", "commonMain", "kotlin",
                       "com", "pokedaisy", "app", "companion", "data")

SHA1 = "31ba55bedc00addf7104debf0e47ca29a6483fd7"
A = dict(species=0x0849CC74, stats=0x084BF220, moves=0x084A1A92, battle=0x084B5044, items=0x08906DA4,
         typeNames=0x084A6898, chart=0x084AFEE0, entries=0x0893D120)
NUM_SPECIES = 1469
MOVES_COUNT = 1039
ITEM_LIMIT = 1200
MAPSEC_COUNT = 0xD6
TYPE_COUNT = 20
TYPE_IDS = [i for i in range(TYPE_COUNT) if i != 9]

CHECKS = dict(species={1: "Bulbasaur", 25: "Pikachu", 35: "Clefairy", 906: "Kombakyu", 1468: "Flague"},
              types={25: (13, 13), 35: (18, 18), 906: (4, 18)},
              gender={25: 127, 35: 191},
              growth={25: 0, 35: 4},
              moves={1: ("Pound", 0, 40), 52: ("Ember", 10, 40), 89: ("Earthquake", 4, 100), 1038: ("Strong Arm", 1, 30)},
              items={1: "Poké Ball", 28: "Potion", 472: "Leftovers", 520: "Oran Berry", 584: "TM01"},
              mapsecs={0x00: "Littleroot Town", 0x10: "Flotshore Trail", 0x58: "Pallet Town", 0x80: "S.S. Tidal"})


def read(rom):
    names, types, gender, growth = {}, {}, {}, {}
    for i in range(1, NUM_SPECIES):
        n = text(rom, A["species"] + 11 * i, 11)
        if not n:
            continue
        names[i] = n
        b = A["stats"] + 0x24 * i
        types[i] = (u8(rom, b + 6), u8(rom, b + 7))
        gender[i] = u8(rom, b + 0x12)
        growth[i] = u8(rom, b + 0x15)
    moves = []
    for i in range(1, MOVES_COUNT):
        n = text(rom, A["moves"] + 17 * i, 17)
        if n:
            b = A["battle"] + 0x18 * i
            moves.append((i, n, u8(rom, b + 3), u8(rom, b + 2)))
    items = {}
    for i in range(1, ITEM_LIMIT):
        if not is_ptr(rom, u32(rom, A["items"] + 0x28 * i + 0x14)):
            break
        n = text(rom, A["items"] + 0x28 * i, 14)
        if n:
            items[i] = n
    chart = {}
    for atk in TYPE_IDS:
        for dfn in TYPE_IDS:
            v = u32(rom, A["chart"] + 4 * (atk * TYPE_COUNT + dfn))
            if v != 0x1000:
                chart[atk * 100 + dfn] = v * 100 // 0x1000
    tnames = {i: text(rom, A["typeNames"] + 9 * i, 9) for i in TYPE_IDS}
    mapsecs = {}
    for i in range(MAPSEC_COUNT):
        p = u32(rom, A["entries"] + 8 * i + 4)
        s = text(rom, p, 24) if is_ptr(rom, p) else None
        if s:
            mapsecs[i] = title(s)
    return dict(names=names, types=types, gender=gender, growth=growth, moves=moves, items=items, chart=chart,
                tnames=tnames, mapsecs=mapsecs)


def check(t):
    assert all(t["names"].get(i) == n for i, n in CHECKS["species"].items()), "species names are wrong"
    assert all(t["types"].get(i) == v for i, v in CHECKS["types"].items()), "species types are wrong"
    assert all(t["gender"].get(i) == v for i, v in CHECKS["gender"].items()), "gender ratios are wrong"
    assert all(t["growth"].get(i) == v for i, v in CHECKS["growth"].items()), "growth rates are wrong"
    info = {i: (n, ty, p) for i, n, ty, p in t["moves"]}
    assert all(info.get(i) == v for i, v in CHECKS["moves"].items()), "moves are wrong"
    assert all(t["items"].get(i) == n for i, n in CHECKS["items"].items()), "item names are wrong"
    assert t["tnames"][18] == "Fairy" and t["tnames"][19] == "Relic" and None not in t["tnames"].values(), "type names"
    c = t["chart"]
    assert c[0 * 100 + 7] == 0 and c[10 * 100 + 12] == 200 and c[13 * 100 + 4] == 0 \
        and c[16 * 100 + 18] == 50 and c[18 * 100 + 16] == 200 and c.get(1 * 100 + 0) == 200, "chart is wrong"  # Dragon on Fairy: 0.5x in Pisces
    assert all(t["mapsecs"].get(i) == n for i, n in CHECKS["mapsecs"].items()), "map sections are wrong"


def header(what):
    return (f"package com.pokedaisy.app.companion.data\n\n"
            f"// GENERATED by scripts/gen_pisces_tables.py from the Pokemon Pisces v1.5.4 ROM (sha1 {SHA1[:8]}...) - do not\n"
            f"// hand-edit. {what}\n")


def write(name, body):
    path = os.path.join(OUT_DIR, name)
    with open(path, "w") as f:
        f.write(body)
    print("wrote", os.path.relpath(path))


def hexes(m):
    return "".join("%02x" % m.get(i, 255) for i in range(max(m) + 1))


def main():
    global OUT_DIR
    args = sys.argv[1:]
    if "--out" in args:
        i = args.index("--out")
        OUT_DIR = args[i + 1]
        del args[i:i + 2]
    if len(args) != 1:
        sys.exit(f"usage: {sys.argv[0]} <Pokemon Pisces (v1.5.4).gba> [--out DIR]")
    rom = open(args[0], "rb").read()
    if hashlib.sha1(rom).hexdigest() != SHA1:
        sys.exit(f"{args[0]}: not Pokemon Pisces v1.5.4")
    t = read(rom)
    check(t)
    print(f"{len(t['names'])} species, {len(t['moves'])} moves, {len(t['items'])} items, {len(t['chart'])} chart pairs, "
          f"{len(t['mapsecs'])} map sections")
    write("SpeciesNamesPisces.kt", header("gSpeciesNames, keyed by the game's own species ids.\n") +
          "\nval speciesNamesPisces: Map<Int, String> = mapOf(\n" +
          "".join(f"    {i} to {kstr(n)},\n" for i, n in sorted(t["names"].items())) + ")\n")
    write("SpeciesTypesPisces.kt", header("gBaseStats types, ids per typeNamesPisces.\n") +
          "\nval speciesTypeDataPisces: Map<Int, SpeciesTypes> = mapOf(\n" +
          "".join(f"    {i} to SpeciesTypes({a}, {b}),\n" for i, (a, b) in sorted(t["types"].items())) + ")\n")
    write("GenderRatiosPisces.kt", header("gBaseStats genderRatio by species id (0 always male, 254\n"
          "// always female, 255 genderless) and growthRate (+0x15: vanilla's GROWTH_* ids).\n") +
          f"\nval genderRatiosPisces: IntArray by lazy {{ unhexRatios(\"{hexes(t['gender'])}\") }}\n"
          f"\nval growthRatesPisces: IntArray by lazy {{ unhexRatios(\"{hexes(t['growth'])}\") }}\n")
    write("MoveDataPisces.kt", header("gMoveNames + gBattleMoves type / power (type ids per typeNamesPisces).\n") +
          "\nval moveDataPisces: Map<Int, MoveInfo> = mapOf(\n" +
          "".join(f"    {i} to MoveInfo({kstr(n)}, {ty}, {p}),\n" for i, n, ty, p in t["moves"]) + ")\n")
    write("ItemNamesPisces.kt", header("gItems names, keyed by the game's own item ids.\n") +
          "\nval itemNamesPisces: Map<Int, String> = mapOf(\n" +
          "".join(f"    {i} to {kstr(n)},\n" for i, n in sorted(t["items"].items())) + ")\n")
    write("TypeChartPisces.kt", header("Vanilla type ids, Fairy 18 and Relic 19 (9 \"???\" unused).\n"
          "// gTypeEffectiveness [20][20] u32 uq4.12; key = atkType*100+defType -> percent, pairs not listed are 100.\n") +
          "\nval typeNamesPisces: Map<Int, String> = mapOf(\n" +
          "".join(f"    {i} to {kstr(s)},\n" for i, s in sorted(t["tnames"].items())) + ")\n\n" +
          "val typeEffectivenessPisces: Map<Int, Int> = mapOf(\n" +
          "".join(f"    {k} to {v},\n" for k, v in sorted(t["chart"].items())) + ")\n")
    write("MapSecDataPisces.kt", header("gRegionMapEntries names by mapsec id. No region-map image\n"
          "// yet, so every entry is region -1 (the MAP tab names the place).\n") +
          "\nval mapSecDataPisces: Map<Int, MapSecInfo> = mapOf(\n" +
          "".join(f"    {i} to MapSecInfo({kstr(n)}, -1, 0, 0, 0, 0),\n" for i, n in sorted(t["mapsecs"].items())) + ")\n")


if __name__ == "__main__":
    main()
