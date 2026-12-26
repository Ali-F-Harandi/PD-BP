#!/usr/bin/env python3
"""Generates the names of Pokémon Unbound v2.1.1.1's French, Italian, Spanish and German translations
(fan translations of the same release: French sha1 0ce2a880..., Italian v7 sha1
8114e0f8..., Spanish v1.25 "No ZA" sha1 e7573638..., German port
v2.1.3 sha1 945c6532... and v2.0.0 sha1 8f47e435..., all 32 MB BPRE) from the ROM the user owns (nothing is downloaded),
so the companion shows its names in the translation's language, like the
other-language Emeralds. The ROM's sha1 picks the language.

    scripts/gen_unbound_fr_tables.py <french, italian or spanish rom.gba> [<english rom.gba>]

Writes shared/src/commonMain/kotlin/.../companion/data/UnboundText{Fr,It,Es,De}Gen.kt: species,
move, item, nature and map section names by Unbound's own ids (the translation keeps every
id, table and RAM address of the English release - it rewrote text in place or
repointed it). Item descriptions aren't written: the app reads them from the
player's ROM (gItems, NativeConfig.itemDescs - the same address as English's).
The MAP reads its names from the ROM too (RomRegionMap); the ones here are for
everything else (the status bar before that's read, the GUIDE). Types stay
English (the app colours them by name).

Where each table is: the literal-pool words FireRed 1.0 loads it from (CFRU
repoints them), at the same place in both releases -
  - gSpeciesNames 0x0966A98C (11-byte names, translated in place);
  - move names: English loads 0x08A40A10, French 0x081B2980 (13-byte names,
    ending at 893 - past that, Unbound's Max Moves keep their English names);
  - gItems 0x08876200 (44-byte struct Item, name inline, .itemId at +14);
  - gNatureNamePointers 0x08463E60;
  - sMapNames 0x083F1CAC (pointers, from MAPSEC 0x58; ALL-CAPS names kept from
    FireRed are title-cased as RomRegionMap does).
Given the English ROM too, it checks that only text changed in those tables
(the item ids, the move count) and that the French names cover the same ids.

The Italian translation (giacomo-spadoni/pokemon-unbound-ita, its patch v7 over
English: MD5 c0b35748...) rewrote every table in place, moves included (its
table is English's own, 0x08A40A10, all 998 names, the Max Moves too), and kept
the header's revision byte at 0.

The Spanish translation v1.25 comes in two builds. "No ZA" is this case again: every
table in place (moves English's own, to 922: past it the table runs into other text),
only the text's strings repointed. The other build adds Legends Z-A's Mega Evolutions
and moves the species, base stats, icons and items with them: its names are written in full (EsZa).

The German translation (its "2.1.1.1 DE Port") is "No ZA"'s case too: every table in place, moves to 922. v2.0.0 and
v2.1.3 differ in three item names and one place name only, so one set of tables covers both: given v2.0.0's ROM this only checks that.
(v2.1.3 loads the map names through code of its own; the pointer table is still English's, in place.)

The English unofficial patch "Unbound ZA Megas" v1.2 (Alphapenguin42's, over English v2.1.1.1: sha1 5a435448...) adds the
same forms and Mega Stones at the same addresses as the Spanish ZA build, in English. English Unbound's names are the
app's own bundled tables, so for it this writes only what the patch added (UnboundTextZaGen.kt: the names that differ
from the English ROM's, which must be given as the second argument, and the added forms' types).
"""
import hashlib
import os
import struct
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_emerald_lang_tables import CHARS, LANG_CHARS  # noqa: E402

OUT_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "shared", "src", "commonMain", "kotlin",
                       "com", "pokedaisy", "app", "companion", "data")
SHA1 = "0ce2a880aa097f1dce4e1db8ee513d0e82d15859"
IT_SHA1 = "8114e0f81eb3581f699c74a5891c7b75a130269d"
ES_SHA1 = "e7573638cd25aa455b933090775de42338a0dcd7"
DE_SHA1 = "945c6532be1a1bc066b09f37055d8e112c2d685d"
DE_V200_SHA1 = "8f47e43555917e33823d3f69efb1b765f9db0896"  # the older port: DE_SHA1's names but for the ones below
DE_V200_MAPSECS = {133: "Schattenbau"}
DE_V200_ITEMS = {210: "Spitzschnab.", 219: "Muschelglock", 458: "Aerodactylon."}
# The other Spanish v1.25 build, with Legends Z-A's Mega Evolutions: 43 forms in species 254-276 (empty slots in the
# others) and 1294-1313, 38 Mega Stones in item slots 729-766, so its species names, base stats and gItems moved (every
# other name table stayed at English's address). Its types for the added forms are written too (SPECIES_INFO_ZA).
ES_ZA_SHA1 = "4f9d1c691828f62c227f9678eed92fe9d2c82905"
SPECIES_ZA, SPECIES_COUNT_ZA = 0x0964C778, 1314
SPECIES_INFO_ZA = 0x0963BC90
ITEMS_ZA, ITEMS_LAST_SLOT_ZA = 0x095FBC90, 766
ZA_FORMS = list(range(254, 277)) + list(range(1294, 1314))
EN_ZA_SHA1 = "5a4354488753896608125d4dbdaa33451b1fbeb7"
EN_SHA1 = "b4776b82a4c7915d0fadeaa27e013523f99dfd94"
B = 0x08000000
SPECIES = 0x0966A98C
SPECIES_COUNT = 1294
MOVES_FR, MOVES_EN = 0x081B2980, 0x08A40A10
MOVES_FR_LAST = 893
MOVES_IT_LAST = 998
MOVES_ES_LAST = 922
ITEMS = 0x08876200
ITEMS_LAST_SLOT = 728  # English's table ends here (0xFF fill); the translation's text runs on after it
NATURES = 0x08463E60
MAP_NAMES, FIRST_MAPSEC, SECTIONS = 0x083F1CAC, 0x58, 109
CH = {**CHARS, **LANG_CHARS["fr"]}
# Per language: (suffix, moves table, last move, chars).
LANGS = {
    SHA1: ("Fr", MOVES_FR, MOVES_FR_LAST, LANG_CHARS["fr"], "FR"),
    IT_SHA1: ("It", MOVES_EN, MOVES_IT_LAST, LANG_CHARS["it"], "IT (Italian v7)"),
    ES_SHA1: ("Es", MOVES_EN, MOVES_ES_LAST, LANG_CHARS["es"], "ES (Spanish v1.25, No ZA)"),
    DE_SHA1: ("De", MOVES_EN, MOVES_ES_LAST, LANG_CHARS["de"], "DE (German v2.1.3)"),
    DE_V200_SHA1: ("De", MOVES_EN, MOVES_ES_LAST, LANG_CHARS["de"], "DE (German v2.0.0)"),
    ES_ZA_SHA1: ("EsZa", MOVES_EN, MOVES_ES_LAST, LANG_CHARS["es"], "ES (Spanish v1.25)"),
}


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
    return s if s and set(s) != {"?"} and s != "-" else None


def u16(d, a):
    return struct.unpack_from("<H", d, a - B)[0]


def u32(d, a):
    return struct.unpack_from("<I", d, a - B)[0]


def items(d, base=ITEMS, last=ITEMS_LAST_SLOT):
    """gItems names by .itemId. A few records hold a pointer to a longer name instead of the
    name (Wise Glasses, ...): read it there."""
    out = {}
    for slot in range(1, last + 1):
        a = base + 44 * slot
        iid = u16(d, a + 14)
        p = u32(d, a)
        n = text(d, p, 20) if B <= p < B + len(d) else text(d, a, 14)
        if n and 0 < iid < 4000 and iid not in out:
            out[iid] = n
    return out


def title_case(s):
    """RomRegionMap.titleCase: ALL-CAPS names in title case, others as they are."""
    if any("a" <= c <= "z" for c in s):
        return s
    out, start = [], True
    for c in s:
        out.append(c.upper() if start else c.lower())
        start = not c.isalpha() and c != "’"
    return "".join(out)


def kstr(s):
    return '"' + s.replace("\\", "\\\\").replace('"', '\\"').replace("$", "\\$") + '"'


def kmap(name, m):
    return (f"internal val {name}: Map<Int, String> by lazy {{\n    mapOf(\n" +
            "".join(f"        {i} to {kstr(n)},\n" for i, n in sorted(m.items())) + "    )\n}\n")


def main_en_za(d, sha):
    """The English ZA Megas patch: what it added over English Unbound (argv[2]), at the ZA builds' addresses."""
    if len(sys.argv) != 3:
        sys.exit("the English ZA Megas build needs the English Unbound v2.1.1.1 ROM as the second argument")
    e = open(sys.argv[2], "rb").read()
    if hashlib.sha1(e).hexdigest() != EN_SHA1:
        sys.exit(f"{sys.argv[2]} isn't Unbound v2.1.1.1 (sha1 {EN_SHA1})")
    species = {i: n for i in range(1, SPECIES_COUNT_ZA) if (n := text(d, SPECIES_ZA + 11 * i, 11)) and not n.startswith("?")}
    en_species = {i: n for i in range(1, SPECIES_COUNT) if (n := text(e, SPECIES + 11 * i, 11)) and not n.startswith("?")}
    item_names = items(d, ITEMS_ZA, ITEMS_LAST_SLOT_ZA)
    en_items = items(e)
    added_species = {i: n for i, n in species.items() if en_species.get(i) != n}
    added_items = {i: n for i, n in item_names.items() if en_items.get(i) != n}
    # Nothing English had is gone or renamed: the patch only fills empty slots and adds past the end.
    assert all(i not in en_species for i in added_species) and all(i not in en_items for i in added_items)
    assert set(en_species) <= set(species) and set(en_items) <= set(item_names)
    assert sorted(added_species) == ZA_FORMS, sorted(added_species)
    assert added_species[254] == "Clefable" and added_species[1313] == "Magearna"
    assert added_items[729] == "Dragoninite" and added_items[766] == "Magearnite" and added_items[54] == "Clefablite"
    kt = (f"package com.pokedaisy.app.companion.data\n\n"
          f"// Generated by scripts/gen_unbound_fr_tables.py from Pokémon Unbound v2.1.1.1 with the ZA Megas patch v1.2\n"
          f"// (sha1 {sha[:8]}...) - do not hand-edit. Only what the patch added over English Unbound (the app's bundled\n"
          f"// names cover the rest): its Mega Evolutions, their Mega Stones and their types.\n\n" +
          kmap("speciesNamesUnboundZa", added_species) + "\n" +
          kmap("itemNamesUnboundZa", added_items) + "\n" +
          "// The Mega Evolutions the patch adds (species 254-276 and 1294-1313): their types, from its base stats.\n"
          "internal val speciesTypesUnboundZa: Map<Int, SpeciesTypes> = mapOf(\n" +
          "".join(f"    {i} to SpeciesTypes({d[SPECIES_INFO_ZA - B + 28 * i + 6]}, {d[SPECIES_INFO_ZA - B + 28 * i + 7]}),\n"
                  for i in ZA_FORMS) + ")\n")
    path = os.path.join(OUT_DIR, "UnboundTextZaGen.kt")
    with open(path, "w", encoding="utf-8") as f:
        f.write(kt)
    print(f"wrote {os.path.relpath(path)}: {len(added_species)} species, {len(added_items)} items")


def main():
    global CH
    if len(sys.argv) not in (2, 3):
        sys.exit(f"usage: {sys.argv[0]} <french, italian or spanish rom.gba> [<english rom.gba>]")
    d = open(sys.argv[1], "rb").read()
    sha = hashlib.sha1(d).hexdigest()
    if sha == EN_ZA_SHA1:
        CH = dict(CHARS)
        return main_en_za(d, sha)
    if sha not in LANGS:
        sys.exit(f"{sys.argv[1]} isn't Unbound v2.1.1.1 FR (sha1 {SHA1}), IT v7 (sha1 {IT_SHA1}) or ES v1.25 (sha1 {ES_SHA1},"
                 f" or {ES_ZA_SHA1} with its Mega Evolutions)")
    sfx, moves_at, moves_last, chars, label = LANGS[sha]
    CH = {**CHARS, **chars}
    za = sfx == "EsZa"
    species_at, species_count = (SPECIES_ZA, SPECIES_COUNT_ZA) if za else (SPECIES, SPECIES_COUNT)
    species = {i: n for i in range(1, species_count) if (n := text(d, species_at + 11 * i, 11)) and not n.startswith("?")}
    moves = {i: n for i in range(1, moves_last + 1) if (n := text(d, moves_at + 13 * i, 13))}
    item_names = items(d, *((ITEMS_ZA, ITEMS_LAST_SLOT_ZA) if za else (ITEMS, ITEMS_LAST_SLOT)))
    natures = [text(d, u32(d, NATURES + 4 * i), 14) for i in range(25)]
    mapsecs = {FIRST_MAPSEC + i: title_case(n) for i in range(SECTIONS) if (n := text(d, u32(d, MAP_NAMES + 4 * i), 32))}
    if sfx == "Fr":
        assert species[1] == "Bulbizarre" and species[4] == "Salamèche" and species[246] == "Embrylex"
        assert moves[1] == "Écras'Face" and moves[33] == "Charge" and moves[45] == "Rugissement"
        assert item_names[13] == "Potion" and item_names[86] == "Repousse" and item_names[348] == "Boîte Costume"
        assert natures[0] == "Hardi" and natures[24] == "Bizarre"
        assert mapsecs[0x59] == "Bélenbourg" and mapsecs[0x61] == "Plateau Indigo"
    elif sfx == "EsZa":
        assert species[1] == "Bulbasaur" and species[252] == "Huevo" and species[989] == "CódigoCero"
        assert species[254] == "Clefable" and species[1313] == "Magearna" and moves[33] == "Placaje"
        assert item_names[13] == "Poción" and item_names[729] == "Dragonitita" and item_names[766] == "Magearnita"
        assert natures[0] == "Fuerte" and mapsecs[0x59] == "Pueblo Bellin"
    elif sfx == "De":
        assert species[1] == "Bisasam" and species[252] == "Ei" and species[989] == "Typ:Null"
        assert moves[1] == "Klaps" and moves[33] == "Tackle" and moves[45] == "Heuler" and moves[922] == "Rapid Flow"
        assert item_names[13] == "Trank" and item_names[86] == "Schutz" and item_names[348] == "Kostümbox"
        assert natures[0] == "Robust" and natures[24] == "Kauzig"
        assert mapsecs[0x59] == "Bellinburg" and mapsecs[0x61] == "Indigo Plateau"
        assert all((item_names[i] == n) == (sha == DE_V200_SHA1) for i, n in DE_V200_ITEMS.items())
    elif sfx == "Es":
        assert species[1] == "Bulbasaur" and species[252] == "Huevo" and species[989] == "CódigoCero"
        assert moves[1] == "Destructor" and moves[33] == "Placaje" and moves[45] == "Gruñido" and moves[922] == "Gig. Fluido"
        assert item_names[13] == "Poción" and item_names[86] == "Repelente" and item_names[348] == "Caja Trajes"
        assert natures[0] == "Fuerte" and natures[24] == "Rara"
        assert mapsecs[0x59] == "Pueblo Bellin" and mapsecs[0x61] == "Meseta Añil"
    else:
        assert species[1] == "Bulbasaur" and species[252] == "Uovo" and species[989] == "Tipo Zero"
        assert moves[1] == "Botta" and moves[33] == "Azione" and moves[45] == "Ruggito"
        assert item_names[13] == "Pozione" and item_names[86] == "Repellente" and item_names[348] == "Box Costumi"
        assert natures[0] == "Ardita" and natures[24] == "Furba"
        assert mapsecs[0x59] == "Borgo Bellin" and mapsecs[0x61] == "Altopiano Indigo"
    if len(sys.argv) == 3:
        e = open(sys.argv[2], "rb").read()
        if hashlib.sha1(e).hexdigest() != EN_SHA1:
            sys.exit(f"{sys.argv[2]} isn't Unbound v2.1.1.1 (sha1 {EN_SHA1})")
        en_species = {i for i in range(1, SPECIES_COUNT) if (n := text(e, SPECIES + 11 * i, 11)) and not n.startswith("?")}
        en_items = items(e)
        print(f"species missing in {label}:", sorted(en_species - set(species))[:20])
        print(f"items missing in {label}:", sorted(set(en_items) - set(item_names))[:20],
              "extra:", sorted(set(item_names) - set(en_items))[:20])
        # Every record keeps its item id (the French one but slot 87, which neither release uses: no name in either).
        moved = [s for s in range(1, ITEMS_LAST_SLOT + 1) if u16(e, ITEMS + 44 * s + 14) != u16(d, ITEMS + 44 * s + 14)]
        assert moved == ([87] if sfx == "Fr" else []), moved
    tail = (f"(moves past {moves_last} keep their English names: the translation's table ends there)"
            if sfx == "Fr" else "(every move, the Max Moves too)" if sfx == "It" else f"(every move to {moves_last}, the Max Moves too)")
    kt = (f"package com.pokedaisy.app.companion.data\n\n"
          f"// Generated by scripts/gen_unbound_fr_tables.py from Pokémon Unbound v2.1.1.1 {label}\n"
          f"// (sha1 {sha[:8]}...) - do not hand-edit. The translation's own names, by Unbound's ids\n"
          f"// {tail}.\n\n" +
          kmap(f"speciesNamesUnbound{sfx}", species) + "\n" +
          kmap(f"moveNamesUnbound{sfx}", moves) + "\n" +
          kmap(f"itemNamesUnbound{sfx}", item_names) + "\n" +
          f"internal val natureNamesUnbound{sfx}: List<String> = listOf(\n" +
          "".join(f"    {kstr(n)},\n" for n in natures) + ")\n\n" +
          kmap(f"mapSecNamesUnbound{sfx}", mapsecs))
    if za:
        # The added forms' types (its base stats, 28 bytes a species: types at +6 / +7, Unbound's type ids).
        kt += ("\n// The Mega Evolutions this build adds (species 254-276 and 1294-1313): their types, from its base stats.\n"
               "internal val speciesTypesUnboundEsZa: Map<Int, SpeciesTypes> = mapOf(\n" +
               "".join(f"    {i} to SpeciesTypes({d[SPECIES_INFO_ZA - B + 28 * i + 6]}, {d[SPECIES_INFO_ZA - B + 28 * i + 7]}),\n"
                       for i in ZA_FORMS) + ")\n")
    path = os.path.join(OUT_DIR, f"UnboundText{sfx}Gen.kt")
    if sha == DE_V200_SHA1:
        want = open(path, encoding="utf-8").read()
        lines = [(a, b) for a, b in zip(kt.splitlines(), want.splitlines(), strict=True) if a != b]
        names = sorted(a for a, _ in lines if not a.startswith("//"))
        assert names == sorted(f"        {i} to {kstr(n)}," for i, n in (*DE_V200_ITEMS.items(), *DE_V200_MAPSECS.items())), names
        print(f"{label}: v2.1.3's names but for {len(names)}; nothing written")
        return
    with open(path, "w", encoding="utf-8") as f:
        f.write(kt)
    print(f"wrote {os.path.relpath(path)}: {len(species)} species, {len(moves)} moves, {len(item_names)} items")


if __name__ == "__main__":
    main()
