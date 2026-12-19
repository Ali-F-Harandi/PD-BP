#!/usr/bin/env python3
"""The Elite Four's and the champion's rematch teams in Platinum and HeartGold / SoulSilver, for NEXT BOSS.

    DECOMPS=<folder with pokeplatinum and pokeheartgold> python3 scripts/gen_gen4_rematch.py [--check]

Writes shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data/GuideGen4RematchGen.kt: boss lines in
gen_gen4_guide.py's format (<key>_2|<trainer id>|<team>), numbers only, and the condition each game switches on:

  - Platinum: each League room's script starts TRAINER_<MEMBER>_REMATCH once FLAG_ARRESTED_CHARON_STARK_MOUNTAIN is set
    (res/field/maps/pokemon_league_*_room/scripts.s; Cynthia's the same). The flag's number comes from
    generated/vars_flags.txt in C enum order (what the decomp's build makes of it, build/generated/vars_flags.h).
  - HeartGold / SoulSilver: each room's script starts TRAINER_<MEMBER>_2 while VAR_UNK_4135 is 8 or more
    (scr_seq_0820_T10R0201.s and the others).

Apart from gen_gen4_guide.py because that one reads files the decomps have since moved; this one only reads what the
rematch teams need, and checks its id tables by working out the first teams again and comparing them with the lines
gen_gen4_guide.py wrote (GuideGen4PlatinumGen.kt, GuideGen4HeartGoldGen.kt).
"""
import json
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DATA = os.path.join(ROOT, "shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data")
OUT = os.path.join(DATA, "GuideGen4RematchGen.kt")


def lines(path):
    with open(path) as f:
        return [l.strip() for l in f if l.strip()]


def defines(path, prefix):
    out = {}
    for m in re.finditer(r"#define\s+(" + prefix + r"\w+)\s+(0x[0-9A-Fa-f]+|\d+)\b", open(path).read()):
        out.setdefault(m.group(1), int(m.group(2), 0))
    return out


def shipped(name, key):
    """The line gen_gen4_guide.py wrote for [key] in [name]."""
    text = open(os.path.join(DATA, name)).read()
    m = re.search(r"^" + key + r"\|.*$", text, re.M)
    assert m, (name, key)
    return m.group(0)


def enum_values(path):
    """A metang enum list (one name a line, `NAME = EXPR` resets) as C numbers it."""
    vals, cur = {}, -1
    for line in open(path):
        line = line.split("#")[0].strip()
        if not line:
            continue
        if "=" in line:
            name, expr = (x.strip() for x in line.split("=", 1))
            v = int(expr, 0) if expr[0].isdigit() else vals[expr]
        else:
            name, v = line, cur + 1
        vals[name], cur = v, v
    return vals


def platinum(dec):
    species = {s: i for i, s in enumerate(lines(os.path.join(dec, "generated/species.txt")))}
    moves = {s: i for i, s in enumerate(lines(os.path.join(dec, "generated/moves.txt")))}
    items = {s: i for i, s in enumerate(lines(os.path.join(dec, "generated/items.txt")))}
    trainers = lines(os.path.join(dec, "generated/trainers.txt"))

    def row(key, name):
        tid = trainers.index("TRAINER_" + name.upper())
        d = json.load(open(os.path.join(dec, "res/trainers/data", name + ".json")))
        team = ";".join(
            f"{p['level']} {species[p['species']]} {items.get(p.get('item') or 'ITEM_NONE', 0)} "
            + ",".join(str(moves[m]) for m in (p.get("moves") or []))
            for p in d["party"])
        return f"{key}|{tid}|{team}"

    members = [("AARON", "elite_four_aaron"), ("BERTHA", "elite_four_bertha"), ("FLINT", "elite_four_flint"),
               ("LUCIAN", "elite_four_lucian"), ("CYNTHIA", "champion_cynthia")]
    for key, name in members:
        assert row(key, name) == shipped("GuideGen4PlatinumGen.kt", key), f"Platinum's {key}: the id tables moved"
    flags = enum_values(os.path.join(dec, "generated/vars_flags.txt"))
    assert flags["FLAG_GAME_COMPLETED"] == 2404
    script = open(os.path.join(dec, "res/field/maps/pokemon_league_aaron_room/scripts.s")).read()
    assert "CallIfSet FLAG_ARRESTED_CHARON_STARK_MOUNTAIN, PokemonLeagueAaronRoom_StartAaronRematchBattle" in script
    return [row(key + "_2", name + "_rematch") for key, name in members], flags["FLAG_ARRESTED_CHARON_STARK_MOUNTAIN"]


def heartgold(dec):
    species = defines(os.path.join(dec, "include/constants/species.h"), "SPECIES_")
    moves = defines(os.path.join(dec, "include/constants/moves.h"), "MOVE_")
    items = defines(os.path.join(dec, "include/constants/items.h"), "ITEM_")
    ids = defines(os.path.join(dec, "include/constants/trainers.h"), "TRAINER_")
    trainers = json.load(open(os.path.join(dec, "files/poketool/trainer/trainers.json")))["trainers"]

    def row(key, tid):
        t = trainers[tid]
        assert t["type"] == "TRTYPE_MON_ITEM_MOVES", (key, t["type"])
        team = ";".join(
            f"{p['level']} {species[p['species']]} {items.get(p.get('item') or 'ITEM_NONE', 0)} "
            + ",".join(str(moves[m]) for m in (p.get("moves") or []) if m != "MOVE_NONE")
            for p in t["party"])
        return f"{key}|{tid}|{team}"

    members = [("WILL", "ELITE_FOUR_WILL_WILL"), ("KOGA", "ELITE_FOUR_KOGA_KOGA"), ("BRUNO", "ELITE_FOUR_BRUNO_BRUNO"),
               ("KAREN", "ELITE_FOUR_KAREN_KAREN"), ("LANCE", "CHAMPION_LANCE")]
    for key, name in members:
        assert row(key, ids["TRAINER_" + name]) == shipped("GuideGen4HeartGoldGen.kt", key), f"HeartGold's {key}: the id tables moved"
    script = open(os.path.join(dec, "files/fielddata/script/scr_seq/scr_seq_0820_T10R0201.s")).read()
    assert "Compare VAR_UNK_4135, 8" in script and "TRAINER_ELITE_FOUR_WILL_WILL_2" in script
    var = defines(os.path.join(dec, "include/constants/vars.h"), "VAR_")["VAR_UNK_4135"]
    return [row(key + "_2", ids["TRAINER_" + name + "_2"]) for key, name in members], var


def main():
    decomps = os.environ.get("DECOMPS")
    if not decomps:
        sys.exit("DECOMPS isn't set (the folder with pokeplatinum and pokeheartgold)")
    pt, pt_flag = platinum(os.path.join(decomps, "pokeplatinum"))
    hg, hg_var = heartgold(os.path.join(decomps, "pokeheartgold"))
    text = "// Generated by scripts/gen_gen4_rematch.py from pret/pokeplatinum and pret/pokeheartgold - do not edit.\n"
    text += "package com.pokedaisy.app.companion.data\n\n"
    text += "/** Platinum's League rooms start their members' rematch teams once this flag is set (Charon arrested at Stark Mountain). */\n"
    text += f"internal const val PT_FLAG_E4_REMATCH = {pt_flag}\n\n"
    text += "/** HeartGold / SoulSilver's League rooms start their members' second teams while this var is 8 or more. */\n"
    text += f"internal const val HG_VAR_E4_REMATCH = 0x{hg_var:X}\n\n"
    text += "/** Platinum's Elite Four and champion rematch teams: <key>_2|trainer id|team (gen_gen4_guide.py's format). */\n"
    text += 'internal val PT_REMATCH_RAW: List<String> = listOf(\n    """\n' + "\n".join(pt) + '\n""",\n)\n\n'
    text += "/** HeartGold / SoulSilver's Elite Four and champion second teams, the same way. */\n"
    text += 'internal val HG_REMATCH_RAW: List<String> = listOf(\n    """\n' + "\n".join(hg) + '\n""",\n)\n'
    if "--check" in sys.argv:
        if open(OUT).read() != text:
            sys.exit(f"{OUT} is stale: run scripts/gen_gen4_rematch.py")
        return
    open(OUT, "w").write(text)
    print(f"wrote {OUT}: {len(pt)} Platinum and {len(hg)} HeartGold / SoulSilver rematch teams")


if __name__ == "__main__":
    main()
