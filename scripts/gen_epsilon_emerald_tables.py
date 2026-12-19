#!/usr/bin/env python3
"""Generates Pokémon Epsilon Emerald's tables (v1.0.0, pokemerrp's demake of the 3DS Hoenn remakes; BPEE, 32 MB, closed)
from the player's ROM (nothing is downloaded).

    scripts/gen_epsilon_emerald_tables.py <Pokemon Epsilon Emerald (v1.0.0).gba> [<retail Emerald.gba>]
    (v1.0.3: compared with v1.0.0's tables; v1.0.4: compared, and its few changed moves written to EpsilonEmeraldV104Gen.kt;
    v1.0.5: compared with v1.0.4's, both files; v1.0.6: compared with v1.0.4's, its changed moves written to
    EpsilonEmeraldV106Gen.kt)

It runs as EMERALD with these laid over Emerald's tables (ActiveTables' `emeraldHack`, `hackTextEpsilonEmerald`). Its engine
is a gcc pokeemerald on an older pokeemerald-expansion battle engine, but it kept Emerald's species and item ids (its own
species from 412, its own items from 377) and the expansion's move ids (Emerald's 1..354, then on to 828). Everything is
read from the ROM:

- the GF header (0x08000100): gSpeciesNames (+0x44, 11 bytes), gMoveNames (+0x48, 13 bytes), gBaseStats (+0xBC: 36-byte
  records, types +6 / +7, gender ratio +0x12, growth rate +0x15), gItems (+0xC8: 36-byte records, name[14], itemId +0x0E,
  pocket +0x1A) and gBattleMoves (+0xCC: 24-byte records, power u16 +2, type +4);
- the type chart, a 19 x 19 table of uq4.12 multipliers (expansion's sTypeEffectivenessTable; FAIRY is type 18), found by
  its NORMAL row; gTypeNames by "Fairy", its 19th (7 bytes each);
- gRegionMapEntries (8 bytes: x, y, width, height, name) through the pointer to "LITTLEROOT TOWN": Emerald's boxes with
  seven sections of its own (SECRET MEADOW, ICE OASIS ...), whose names are written here.

Its text is mixed case ("Bulbasaur", "Potion"; the map in capitals), so names are written as the ROM has them (`ownCase`).
"""
import hashlib
import os
import struct
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_emerald_lang_tables import CHARS  # noqa: E402

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "shared", "src", "commonMain", "kotlin",
                   "com", "pokedaisy", "app", "companion", "data", "EpsilonEmeraldGen.kt")
SHA1 = "8decf0571ba3f17d31c76168346e240a14e248ce"
# v1.0.3 (sha1 fec5d319..., the author's BPS over retail Emerald): its tables are checked equal to v1.0.0's (the file is
# written from v1.0.0 only; given v1.0.3, it's compared, the header lines aside).
SHA1_V1_0_3 = "fec5d3190cf396fa21d4bed815f088289501a78d"
# v1.0.4 (sha1 87913392..., the author's BPS over retail Emerald): compared the same way.
SHA1_V1_0_4 = "879133929202eb7adf6bd130e0dcf233c89c85f9"
# v1.0.5 (sha1 1ee631fa..., the author's BPS over retail Emerald): compared with v1.0.4's (EpsilonEmeraldGen.kt +
# EpsilonEmeraldV104Gen.kt), nothing written.
SHA1_V1_0_5 = "1ee631faecf8aad1c7c12fe12cdb96d6e308a21b"
# v1.0.6 (sha1 5efff352..., the author's BPS over retail Emerald, the build its site's patcher serves): compared with
# v1.0.4's; HIDDEN POWER's power went from 1 (worked out from the IVs) to a flat 60.
SHA1_V1_0_6 = "5efff35296f6510b56400861514a03d5887e8fa7"
EMERALD_SHA1 = "f3ae088181bf583e55daf962a92bb46f4f1d07b7"
B = 0x08000000
SPECIES_EGG = 446          # a blank record between OBSTAGOON (445) and the UNOWN forms
LAST_SPECIES = 564         # gMonIconTable's 565 entries
MOVES = 829                # Z-moves (BREAKNECK BLITZ ...) from here
TYPES = 19
BASE_STATS_SIZE = 36
ITEM_SIZE = 36
MOVE_SIZE = 24
# ROM pocket ids -> the app's POCKET_* (Telemetry.kt).
POCKETS = {1: 0, 2: 1, 3: 2, 4: 3, 5: 4}
CH = dict(CHARS)


def u8(d, a):
    return d[a - B]


def u16(d, a):
    return struct.unpack_from("<H", d, a - B)[0]


def u32(d, a):
    return struct.unpack_from("<I", d, a - B)[0]


def text(d, a, maxlen):
    out = []
    for b in d[a - B:a - B + maxlen]:
        if b == 0xFF:
            break
        if b in (0xFA, 0xFB, 0xFE):
            out.append(" ")
            continue
        if b not in CH:
            return None
        out.append(CH[b])
    s = " ".join("".join(out).split())
    return s if s and set(s) not in ({"?"}, {"-"}) else None


def encode(s):
    rev = {v: k for k, v in CH.items()}
    return bytes(rev[c] for c in s) + b"\xff"


def header(d, off):
    return struct.unpack_from("<I", d, 0x100 + off)[0]


def find_chart(d):
    row = [1, 1, 1, 1, 1, .5, 1, 0, .5, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1]
    pat = b"".join(struct.pack("<H", int(x * 0x1000)) for x in row)
    i = d.find(pat)
    assert i >= 0 and d.find(pat, i + 1) < 0, "the type chart's NORMAL row isn't found once"
    out = {}
    for atk in range(TYPES):
        for dfn in range(TYPES):
            x = struct.unpack_from("<H", d, i + 2 * (atk * TYPES + dfn))[0]
            if x != 0x1000:
                out[atk * 100 + dfn] = x * 100 // 0x1000
    return B + i, out


def read(d):
    names, moves, info, items, battle = header(d, 0x44), header(d, 0x48), header(d, 0xBC), header(d, 0xC8), header(d, 0xCC)
    sp, ty, gr, gw = {}, {}, [], []
    for i in range(LAST_SPECIES + 1):
        a = info + BASE_STATS_SIZE * i
        if 0 < i and i != SPECIES_EGG:
            n = text(d, names + 11 * i, 11)
            if n:
                sp[i] = n
                ty[i] = (u8(d, a + 6), u8(d, a + 7))
        gr.append(u8(d, a + 0x12))
        gw.append(u8(d, a + 0x15))
    mv = {}
    for i in range(1, MOVES):
        a = battle + MOVE_SIZE * i
        mv[i] = (text(d, moves + 13 * i, 13), u8(d, a + 4), min(u16(d, a + 2), 255))
    it, pockets = {}, {}
    i = 1
    while u16(d, items + ITEM_SIZE * i + 0x0E) in (i, 0):
        a = items + ITEM_SIZE * i
        n = text(d, a, 14)
        if n and u16(d, a + 0x0E) == i:
            it[i] = n
            p = POCKETS.get(u8(d, a + 0x1A))
            if p is not None:
                pockets[i] = p
        i += 1
    tm_items = sorted(k for k, p in pockets.items() if p == 2)
    tn_at = d.find(encode("Fairy")) - 7 * 18
    tn = {k: text(d, B + tn_at + 7 * k, 7) for k in range(TYPES)}
    chart_at, chart = find_chart(d)
    lr = d.find(encode("LITTLEROOT TOWN"))
    ref = d.find(struct.pack("<I", B + lr))
    entries = B + ref - 4
    ms = {}
    for k in range(0xD5):
        p = u32(d, entries + 8 * k + 4)
        ms[k] = text(d, p, 32) if B <= p < B + len(d) else None
    return dict(species=sp, types=ty, gender=gr, growth=gw, moves=mv, items=it, pockets=pockets, tm_items=tm_items,
                type_names=tn, chart=chart, chart_at=chart_at, mapsecs=ms, entries=entries)


def kstr(s):
    return '"' + s.replace("\\", "\\\\").replace('"', '\\"').replace("$", "\\$") + '"'


def main():
    if len(sys.argv) not in (2, 3):
        sys.exit(__doc__)
    d = open(sys.argv[1], "rb").read()
    sha = hashlib.sha1(d).hexdigest()
    if sha not in (SHA1, SHA1_V1_0_3, SHA1_V1_0_4, SHA1_V1_0_5, SHA1_V1_0_6):
        sys.exit("not Pokemon Epsilon Emerald v1.0.0 / v1.0.3 / v1.0.4 / v1.0.5 / v1.0.6 "
                 "(sha1 8decf057... / fec5d319... / 87913392... / 1ee631fa... / 5efff352...)")
    t = read(d)
    # What the game shows: CLEFAIRY is Fairy, its chart's FAIRY row hits DRAGON twice, ROOST is 355, TM51 follows HM08.
    assert t["species"][1] == "Bulbasaur" and t["species"][445] == "Obstagoon" and t["types"][35] == (18, 18)
    assert t["type_names"][18] == "Fairy" and t["type_names"][0] == "Normal" and t["chart"][18 * 100 + 16] == 200
    assert t["moves"][355][0] == "Roost" and t["moves"][828][0] == "Hydro Steam" and t["moves"][1] == ("Pound", 0, 40)
    assert t["items"][13] == "Potion" and t["items"][339] == "HM01" and len(t["tm_items"]) == 118
    assert t["tm_items"][:58] == list(range(289, 347))
    # Emerald's sections but seven, which the reader renames (their boxes stay Emerald's).
    base = {}
    if len(sys.argv) == 3:
        em = open(sys.argv[2], "rb").read()
        assert hashlib.sha1(em).hexdigest() == EMERALD_SHA1, "the second ROM isn't retail Emerald"
        bt = 0x085A147C
        for k in range(0xD5):
            base[k] = text(em, u32(em, bt + 8 * k + 4), 32)
    # In the shared Emerald table's casing ("Fiery Path"): the app cases them as the game does.
    secs = {k: v.title() for k, v in t["mapsecs"].items() if v and (not base or (base.get(k) or "").upper() != v.upper())}
    if base:
        assert sorted(secs) == [54, 66, 75, 77, 200], secs   # SECRET MEADOW, SECRET SHORE, ICE OASIS, SECRET ISLET, DELTA METEOR
    rows = lambda m, f: "".join(f"            {k} to {f(v)},\n" for k, v in sorted(m.items()))
    out = ["package com.pokedaisy.app.companion.data\n\n",
           "// GENERATED by scripts/gen_epsilon_emerald_tables.py from the Pokemon Epsilon Emerald v1.0.0 ROM - do not hand-edit.\n",
           "// Names in the ROM's own casing, by its ids (Emerald's species and items, its own past them; the expansion's moves),\n",
           f"// laid over Emerald's (ActiveTables' emeraldHack). Type chart at 0x{t['chart_at']:08X}, gRegionMapEntries at 0x{t['entries']:08X}.\n\n",
           "internal val hackTextEpsilonEmerald: HackText by lazy {\n    HackText(\n",
           "        species = speciesNamesEpsilonEmerald,\n",
           "        types = speciesTypesEpsilonEmerald,\n",
           "        moves = movesEpsilonEmerald,\n",
           "        items = itemNamesEpsilonEmerald,\n",
           "        mapSecs = mapOf(\n", rows(secs, kstr), "        ),\n",
           "        typeNames = mapOf(18 to \"Fairy\"),\n",
           "        typeChart = typeChartEpsilonEmerald,\n",
           "        genderRatios = unhexRatios(\"" + bytes(t["gender"]).hex() + "\"),\n",
           "        growthRates = unhexBytes(\"" + bytes(t["growth"]).hex() + "\"),\n",
           "        ownCase = true,\n    )\n}\n\n",
           "// One lazy table each: a single initializer of them all would pass the JVM's 64 KB a method.\n",
           "private val speciesNamesEpsilonEmerald: Map<Int, String> by lazy {\n    mapOf(\n", rows(t["species"], kstr), "    )\n}\n\n",
           "private val speciesTypesEpsilonEmerald: Map<Int, SpeciesTypes> by lazy {\n    mapOf(\n",
           rows(t["types"], lambda v: f"SpeciesTypes({v[0]}, {v[1]})"), "    )\n}\n\n",
           "private val movesEpsilonEmerald: Map<Int, MoveInfo> by lazy {\n    mapOf(\n",
           rows({k: v for k, v in t["moves"].items() if v[0]}, lambda v: f"MoveInfo({kstr(v[0])}, {v[1]}, {v[2]})"), "    )\n}\n\n",
           "private val itemNamesEpsilonEmerald: Map<Int, String> by lazy {\n    mapOf(\n", rows(t["items"], kstr), "    )\n}\n\n",
           "/** Its 19 x 19 uq4.12 chart (atk * 100 + def -> percent, 100s left out). */\n",
           "internal val typeChartEpsilonEmerald: Map<Int, Int> by lazy {\n    mapOf(\n",
           "".join(f"        {k} to {v},\n" for k, v in sorted(t["chart"].items())), "    )\n}\n\n",
           "/** Each item's own pocket (gItems +0x1A, as the app's POCKET_*): its bag shows a pocket's items only, so the slots its\n",
           " * Items pocket shares with an Emerald save's old Key Items and Poké Balls stay out. */\n",
           "internal val ITEM_POCKETS_EPSILON_EMERALD: Map<Int, Int> by lazy {\n    mapOf(\n",
           "".join(f"        {k} to {v},\n" for k, v in sorted(t["pockets"].items())), "    )\n}\n\n",
           "/** The TM pocket's bits in order: TM01 .. TM50, HM01 .. HM08, TM51 .. TM110 (the TM pocket's items by id). */\n",
           "internal val TM_ITEMS_EPSILON_EMERALD: IntArray = intArrayOf(\n",
           "".join(f"    {', '.join(str(x) for x in t['tm_items'][i:i + 16])},\n" for i in range(0, len(t['tm_items']), 16)), ")\n"]
    if sha == SHA1_V1_0_4:
        sys.exit(write_v1_0_4(t, out))
    if sha == SHA1_V1_0_5:
        sys.exit(write_v1_0_4(t, out, check_only=True))
    if sha == SHA1_V1_0_6:
        sys.exit(write_v1_0_6(t, out))
    if sha == SHA1_V1_0_3:
        body = lambda text: [l for l in text.split("\n") if not l.startswith("// ")]
        with open(OUT, encoding="utf-8") as f:
            same = body(f.read()) == body("".join(out))
        print("v1.0.3's tables", "equal v1.0.0's" if same else "DIFFER from v1.0.0's")
        sys.exit(0 if same else 1)
    with open(OUT, "w", encoding="utf-8") as f:
        f.write("".join(out))
    print("wrote", os.path.relpath(OUT), f": {len(t['species'])} species, {sum(1 for v in t['moves'].values() if v[0])} moves, "
          f"{len(t['items'])} items, {len(secs)} map sections, {len(t['chart'])} chart entries")


OUT_V1_0_4 = os.path.join(os.path.dirname(OUT), "EpsilonEmeraldV104Gen.kt")
OUT_V1_0_6 = os.path.join(os.path.dirname(OUT), "EpsilonEmeraldV106Gen.kt")


def write_v1_0_6(t, out):
    """v1.0.6: every table v1.0.0's but its moves (compared, the header lines aside), the moves v1.0.4's
    (EpsilonEmeraldV104Gen.kt) but the few written to EpsilonEmeraldV106Gen.kt as an overlay over it
    (hackTextEpsilonEmeraldV1_0_6)."""
    move_line = lambda l: l.lstrip().split(" to MoveInfo(")[0] if " to MoveInfo(" in l else None
    body = lambda text: [l for l in text.split("\n") if not l.startswith("// ") and move_line(l) is None]
    with open(OUT, encoding="utf-8") as f:
        old = f.read()
    if body(old) != body("".join(out)):
        print("v1.0.6's tables DIFFER from v1.0.0's past its moves")
        return 1
    known = {int(move_line(l)): l.strip() for l in old.split("\n") if move_line(l)}
    with open(OUT_V1_0_4, encoding="utf-8") as f:
        known.update({int(move_line(l)): l.strip() for l in f.read().split("\n") if move_line(l)})
    line = lambda k, v: f"{k} to MoveInfo({kstr(v[0])}, {v[1]}, {v[2]}),"
    changed = {k: v for k, v in t["moves"].items() if v[0] and known.get(k) != line(k, v)}
    assert changed and len(changed) < 20, changed
    with open(OUT_V1_0_6, "w", encoding="utf-8") as f:
        f.write("package com.pokedaisy.app.companion.data\n\n"
                "// GENERATED by scripts/gen_epsilon_emerald_tables.py from the Pokemon Epsilon Emerald v1.0.6 ROM - do not hand-edit.\n"
                "// Its tables are v1.0.4's (EpsilonEmeraldV104Gen.kt, compared) but these moves' type / power.\n\n"
                "internal val hackTextEpsilonEmeraldV1_0_6: HackText by lazy {\n"
                "    val base = hackTextEpsilonEmeraldV1_0_4\n"
                "    HackText(\n"
                "        species = base.species, types = base.types, items = base.items, mapSecs = base.mapSecs,\n"
                "        moves = base.moves + mapOf(\n"
                + "".join(f"            {line(k, v)}\n" for k, v in sorted(changed.items())) +
                "        ),\n"
                "        typeNames = base.typeNames, typeChart = base.typeChart, genderRatios = base.genderRatios,\n"
                "        growthRates = base.growthRates, ownCase = true,\n"
                "    )\n}\n")
    print("wrote", os.path.relpath(OUT_V1_0_6), f": v1.0.4's tables but {len(changed)} moves")
    return 0


def write_v1_0_4(t, out, check_only=False):
    """v1.0.4: every table v1.0.0's (compared, the header lines aside) but a few moves' type / power, which go into
    EpsilonEmeraldV104Gen.kt as an overlay (hackTextEpsilonEmeraldV1_0_4). Needs retail Emerald as the second ROM, like
    v1.0.0's run (the map sections are compared against it)."""
    move_line = lambda l: l.lstrip().split(" to MoveInfo(")[0] if " to MoveInfo(" in l else None
    body = lambda text: [l for l in text.split("\n") if not l.startswith("// ") and move_line(l) is None]
    with open(OUT, encoding="utf-8") as f:
        old = f.read()
    if body(old) != body("".join(out)):
        print("v1.0.4's tables DIFFER from v1.0.0's past its moves")
        return 1
    olds = {int(move_line(l)): l.strip() for l in old.split("\n") if move_line(l)}
    changed = {k: v for k, v in t["moves"].items() if v[0] and olds.get(k) != f"{k} to MoveInfo({kstr(v[0])}, {v[1]}, {v[2]}),"}
    assert changed and len(changed) < 20, changed
    text = ("package com.pokedaisy.app.companion.data\n\n"
                "// GENERATED by scripts/gen_epsilon_emerald_tables.py from the Pokemon Epsilon Emerald v1.0.4 ROM - do not hand-edit.\n"
                "// Its tables are v1.0.0's (EpsilonEmeraldGen.kt, compared) but these moves' type / power.\n\n"
                "internal val hackTextEpsilonEmeraldV1_0_4: HackText by lazy {\n"
                "    val base = hackTextEpsilonEmerald\n"
                "    HackText(\n"
                "        species = base.species, types = base.types, items = base.items, mapSecs = base.mapSecs,\n"
                "        moves = base.moves + mapOf(\n"
                + "".join(f"            {k} to MoveInfo({kstr(v[0])}, {v[1]}, {v[2]}),\n" for k, v in sorted(changed.items())) +
                "        ),\n"
                "        typeNames = base.typeNames, typeChart = base.typeChart, genderRatios = base.genderRatios,\n"
                "        growthRates = base.growthRates, ownCase = true,\n"
                "    )\n}\n")
    if check_only:
        lines = lambda x: [l for l in x.split("\n") if not l.startswith("// ")]
        with open(OUT_V1_0_4, encoding="utf-8") as f:
            same = lines(f.read()) == lines(text)
        print("its tables", "equal v1.0.4's" if same else "DIFFER from v1.0.4's")
        return 0 if same else 1
    with open(OUT_V1_0_4, "w", encoding="utf-8") as f:
        f.write(text)
    print("wrote", os.path.relpath(OUT_V1_0_4), f": v1.0.0's tables but {len(changed)} moves")
    return 0


if __name__ == "__main__":
    main()
