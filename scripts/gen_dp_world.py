#!/usr/bin/env python3
"""Diamond / Pearl's (USA rev 5) GUIDE data and Town Map tables, from pret/pokediamond: numbers and place names only.

    DECOMPS=<dir> python3 scripts/gen_dp_world.py [--check]

The line formats are scripts/gen_gen4_guide.py's (Platinum's: see its doc). pokediamond keeps most of the cart's data as the
cart's own binary files, so they are read as such (all little-endian):
  - arm9/src/map_header.c: each map header's matrix, scripts, encounter file (ENCDATA(diamond, pearl)), events, place;
  - files/fielddata/encountdata/{d,p}_enc_data: 424 bytes, Platinum's layout (walking rate, 12 x {level, species}, two
    swarm species, the day pair, the night pair, ..., then five water tables of {rate, 5 x {u8 max, u8 min, species}}:
    surf at 204, rock smash (unused), old rod at 292, good at 336, super at 380);
  - files/fielddata/eventdata/zone_event_release: the background events (20 bytes: script, ...), then the object events
    (32 bytes: ... flag at 8, script at 10). An item ball runs script 7000 + n (member 370's n-th script sets VAR_0x8008
    the item, VAR_0x8009 the count; done = the object's flag), a hidden item 8000 + n (UNK_020F2DB4's row with index n:
    item, count; done = flag 730 + n);
  - files/fielddata/script/scr_seq_release: the maps' scripts, in Platinum's command numbers (its asm/macros/scrcmd.inc and
    include/data/scripts/scrcmd.h give each one's arguments; DP_COMMANDS the ones pokediamond's scrcmd.c reads otherwise). PEOPLE: gift Pokemon, eggs, trades and items handed over. A
    done flag only where the block that hands it over sets one the same script file also checks: no guessed marks;
  - files/poketool/trainer/trdata.json: the bosses' teams (the ids are Platinum's);
  - files/fielddata/mapmatrix/map_matrix member 0: the main matrix, each 32 x 32 block's map header (the Town Map's grid);
  - overlay 66's ov66_021D990C: the Town Map's fly locations (map header, first-arrival id, shape, colour, special, x, y).

Decomps: $POKEDIAMOND or $DECOMPS/pokediamond, else ~/Projects/tests/decomps/pokediamond; $DECOMPS/pokeplatinum for the
script commands.
"""
import json
import os
import re
import struct
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_dp_field_tables import decomp  # noqa: E402
from gen_gen4_guide import kraw  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT_DIR = os.path.join(ROOT, "shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data")
ITEM_BALL_SCRIPTS = 370
HIDDEN_FLAGS = 730
TRAINER_FLAGS = 1360
GAME_COMPLETED = 0x964   # sub_0205EE18's flag, set entering the Hall of Fame (Platinum's FLAG_GAME_COMPLETED)
SYSTEM_FLAGS = 2400   # past the stories' own: the game's switches, first arrivals, the ones cleared each day
ADD_ITEM_SCRIPTS = (2016, 2044)   # Platinum's CommonScript_AddItemQuantity(NoLineFeed)


def u16(b, o):
    return struct.unpack_from("<H", b, o)[0]


def u32(b, o):
    return struct.unpack_from("<I", b, o)[0]


def constants(path, prefix):
    return {k: int(v, 0) for k, v in re.findall(r"^#define (" + prefix + r"\w+)\s+(0x[0-9A-Fa-f]+|\d+)\b", open(path).read(), re.M)}


def asm_bytes(path, label):
    body = open(path).read().split(label + ":", 1)[1]
    out = bytearray()
    for line in body.split("\n")[1:]:
        t = line.strip()
        if not t or t.startswith(";") or t.startswith(".balign"):
            continue
        if not t.startswith(".byte"):
            break
        out += bytes(int(x, 16) for x in t[5:].split(","))
    return bytes(out)


NEW_GAME_SCRIPT = 377   # sets the flags that hide what the story brings later
LOTTERY = "JUBILIFE_TV_1F"   # its prizes are drawn: not a thing to come and get

# --- scripts

# Commands whose arguments aren't Platinum's in Diamond / Pearl (pokediamond's gScriptCmdTable against its scrcmd.c).
DP_COMMANDS = {285: [1, 1, 2], 293: [2, 2], 649: [2, 1, 1], 708: [1, 2], 709: [1, 2], 710: [1, 2], 711: [1, 2], 712: [1, 2],
               713: [1, 2, 2, 1], 714: [1], 715: [1, 2], 716: [1, 2], 717: [1, 2], 718: [1], 719: [1], 720: [1]}
# {mode, variable}, the variable only in mode 2 (Strength, Flash, Defog: on, off, or asking which).
MODE_COMMANDS = ("DoStrengthFunc", "DoFlashFunc", "DoDefogFunc")

def commands(platinum):
    names = re.findall(r"ScriptCommand\((\w+),", open(os.path.join(platinum, "include/data/scripts/scrcmd.h")).read())
    number = {n: i for i, n in enumerate(names)}
    inc = open(os.path.join(platinum, "asm/macros/scrcmd.inc")).read()
    width = {".byte": 1, ".short": 2, ".long": 4}
    out = {}
    for name, body in re.findall(r"^\s*\.macro (\w+)[^\n]*\n(.*?)^\s*\.endm", inc, re.S | re.M):
        lines = [l.strip() for l in body.split("\n") if l.strip()]
        head = re.match(r"\.short (SCRCMD_\w+)$", lines[0]) if lines else None
        if not head or head.group(1) not in number:
            continue
        plain = all(l.split()[0] in width for l in lines)
        op = number[head.group(1)]
        if op not in out or plain and not out[op][2]:
            out[op] = (name, [width[l.split()[0]] for l in lines[1:] if l.split()[0] in width], plain)
    return out


def entries(d):
    """A script file's entry points: relative offsets up to the 0xFD13 that ends them."""
    out, o = [], 0
    while o + 4 <= len(d) and u16(d, o) != 0xFD13:
        t = o + 4 + u32(d, o)
        if t >= len(d):
            break
        out.append(t)
        o += 4
    return out


def walk(d, ops):
    """Every command reached from the entry points ({offset: (name, args)}), and the offsets jumped to."""
    seen, labels, todo = {}, set(entries(d)), list(entries(d))
    while todo:
        o = todo.pop()
        while o not in seen and o + 2 <= len(d) and u16(d, o) in ops:
            name, widths, _ = ops[u16(d, o)]
            p, args = o + 2, []
            if name in MODE_COMMANDS and d[p] != 2:
                widths = [1]
            if p + sum(widths) > len(d):
                break
            for w in widths:
                args.append(int.from_bytes(d[p:p + w], "little", signed=w == 4))
                p += w
            seen[o] = (name, args)
            if name in ("GoTo", "Call", "GoToIf", "CallIf"):
                t = p + args[-1]
                if 0 <= t < len(d):
                    labels.add(t)
                    todo.append(t)
            if name in ("End", "Return", "GoTo", "ReturnCommonScript"):
                break
            o = p
    return seen, labels


def handed_over(d, ops, trades):
    """(kind, id, done flag, count, wanted) for each Pokemon, egg, trade or item a map's script file [d] hands over."""
    code, labels = walk(d, ops)
    order, starts = sorted(code), entries(d)
    checked = {a[0] for n, a in code.values() if n == "CheckFlag"}
    out = []
    for i, o in enumerate(order):
        name, a = code[o]
        first = next((j for j in range(i, -1, -1) if order[j] in labels), 0)
        last = next((j for j in range(i + 1, len(order)) if order[j] in labels), len(order))

        def got():
            near = [(abs(j - i), code[order[j]][1][0]) for j in range(first, last)
                    if code[order[j]][0] == "SetFlag" and code[order[j]][1][0] in checked and code[order[j]][1][0] < SYSTEM_FLAGS]
            return min(near)[1] if near else 0

        # (A script can name its item once at its start, then hand it over in another block: back to its entry point.)
        entry = max((e for e in starts if e <= o), default=0)

        def var(v):
            for j in range(i - 1, -1, -1):
                if order[j] < entry:
                    break
                n, b = code[order[j]]
                if n == "SetVarFromValue" and b[0] == v:
                    return b[1]
            return None
        if name == "GivePokemon" and 0 < a[0] < 494:
            out.append(("MON", a[0], got(), a[1], 0))
        elif name == "GiveEgg" and 0 < a[0] < 494:
            out.append(("EGG", a[0], got(), 1, 0))
        elif name == "InitNPCTrade":
            out.append(("TRADE", trades[a[0]][0], 0, 1, trades[a[0]][1]))
        elif name == "AddItem" and 0 < a[0] < 0x4000:
            out.append(("GIFT", a[0], got(), a[1], 0))
        elif name == "CallCommonScript" and a[0] in ADD_ITEM_SCRIPTS:
            item, count = var(0x8004), var(0x8005)
            if item and item < 0x4000:
                out.append(("GIFT", item, got(), count if count and count < 0x4000 else 1, 0))
    return out


# --- encounters, events

def encounter_row(set_id, d):
    assert len(d) == 424, (set_id, len(d))
    land = " ".join(f"{u32(d, 4 + i * 8)}:{u32(d, 8 + i * 8)}" for i in range(12))
    pair = lambda o: f"{u32(d, o)},{u32(d, o + 4)}"
    cells = ["E", str(set_id), str(u32(d, 0)), land, pair(108), pair(116)]
    for base in (204, 292, 336, 380):
        cells += [str(u32(d, base)), " ".join(f"{d[base + 5 + i * 8]}-{d[base + 4 + i * 8]}:{u32(d, base + 8 + i * 8)}" for i in range(5))]
    return "|".join(cells)


def events(d):
    """An event file's background events' scripts and object events' (flag, script)."""
    n = u32(d, 0)
    bg = [u16(d, 4 + i * 20) for i in range(n)]
    o = 4 + n * 20
    n = u32(d, o)
    return bg, [(u16(d, o + 4 + i * 32 + 8), u16(d, o + 4 + i * 32 + 10)) for i in range(n)]


def item_balls(d, ops):
    """The item balls' script file: n -> (item, count)."""
    code, _ = walk(d, ops)
    out = {}
    for n, o in enumerate(entries(d)):
        got = {}
        for at in sorted(k for k in code if k >= o)[:2]:
            if code[at][0] == "SetVarFromValue":
                got[code[at][1][0]] = code[at][1][1]
        if 0x8008 in got:
            out[n] = (got[0x8008], got.get(0x8009, 1))
    return out


def drop_berry_shops(people, first, last):
    """A place that hands out more than three berries is one that gives a random one each day: not listed."""
    berry = lambda l: l.split("|")[1] == "GIFT" and first <= int(l.split("|")[2]) <= last and l.split("|")[3] == "0"
    many = {pl for pl in {l.split("|")[0] for l in people} if sum(berry(l) and l.split("|")[0] == pl for l in people) > 3}
    return [l for l in people if not (berry(l) and l.split("|")[0] in many)]


def main():
    src = decomp()
    platinum = os.path.join(os.environ.get("DECOMPS", os.path.expanduser("~/Projects/tests/my-rom-hacks/build")), "pokeplatinum")
    ops = commands(platinum)
    ops.update({n: (f"dp{n}", widths, True) for n, widths in DP_COMMANDS.items()})
    data = lambda path, n: open(os.path.join(src, "files", path, f"narc_{n:04d}.bin"), "rb").read()
    const = lambda name, prefix: constants(os.path.join(src, "include/constants", name), prefix)
    species, moves, items = const("species.h", "SPECIES_"), const("moves.h", "MOVE_"), const("items.h", "ITEM_")
    mapsecs = const("map_sections.h", "MAPSEC_")
    names = {int(i): n for i, n in re.findall(
        r'<row id="narc_0382_\d+" index="(\d+)">.*?<language name="English">(.*?)</language>',
        open(os.path.join(src, "files/msgdata/msg/narc_0382.gmm")).read(), re.S)}
    header_rows = [l for l in open(os.path.join(src, "arm9/src/map_header.c")) if l.startswith("    { NARC_area_data")]
    assert len(header_rows) == 559, len(header_rows)
    headers = []
    for l in header_rows:
        enc = re.search(r"ENCDATA\(NARC_d_enc_data_narc_(\d+)_bin, NARC_p_enc_data_narc_(\d+)_bin\)", l)
        headers.append(dict(
            place=mapsecs[re.search(r"\bMAPSEC_\w+", l).group(0)],
            matrix=int(re.search(r"NARC_map_matrix_narc_(\d+)_bin", l).group(1)),
            scripts=int(re.search(r"NARC_scr_seq_release_narc_(\d+)_bin", l).group(1)),
            events=int(re.search(r"NARC_zone_event_release_narc_(\d+)_bin", l).group(1)),
            enc=(int(enc.group(1)), int(enc.group(2))) if enc else None,
            # pokediamond's own names, one spelling put right.
            name=re.search(r"// MAP_(\w+)", l).group(1).replace("JUBLIFE", "JUBILIFE"),
        ))

    # The wild Pokemon, by game.
    wild = {}
    for game, k in (("d", 0), ("p", 1)):
        rows = [f"M|{i}|{h['enc'][k]}" for i, h in enumerate(headers) if h["enc"]]
        rows += [encounter_row(n, data(f"fielddata/encountdata/{game}_enc_data", n)) for n in sorted({h["enc"][k] for h in headers if h["enc"]})]
        wild[game] = rows

    # The bosses: Platinum's trainer ids, their own teams. One League: no rematch teams (no trainer has a second set).
    trdata = json.load(open(os.path.join(src, "files/poketool/trainer/trdata.json")))["trdata"]
    bosses = []
    for key, tid in (("ROARK", 246), ("GARDENIA", 315), ("MAYLENE", 317), ("WAKE", 316), ("FANTINA", 318), ("BYRON", 250),
                     ("CANDICE", 319), ("VOLKNER", 320), ("AARON", 261), ("BERTHA", 262), ("FLINT", 263), ("LUCIAN", 264),
                     ("CYNTHIA", 267)):
        t = trdata[tid]
        assert t["index"] == tid and key in t["name"].upper(), (key, t["name"])
        bosses.append(f"{key}|{tid}|" + ";".join(
            f"{p['level']} {species[p['species']]} {items[p.get('item') or 'ITEM_NONE']} "
            + ",".join(str(moves[m]) for m in p.get("moves", []) if m != "MOVE_NONE") for p in t["party"]))

    # HERE: item balls, hidden items, people.
    balls = item_balls(data("fielddata/script/scr_seq_release", ITEM_BALL_SCRIPTS), ops)
    raw = asm_bytes(os.path.join(src, "arm9/asm/unk_02038C78.s"), "UNK_020F2DB4")
    hidden = {u16(raw, i * 8 + 6): (u16(raw, i * 8), raw[i * 8 + 2]) for i in range(229)}
    trades = []
    for n in range(4):
        d = data("fielddata/pokemon_trade/fld_trade", n)
        trades.append((u32(d, 0), u32(d, 0x4C)))
    matrix = open(os.path.join(src, "files/fielddata/mapmatrix/map_matrix/narc_0000.bin"), "rb").read()
    w, h, has_headers, has_heights, prefix = matrix[:5]
    assert (w, h, has_headers) == (30, 30, 1)
    grid_headers = [u16(matrix, 5 + prefix + i * 2) for i in range(900)]
    main_headers = sorted({x for x in grid_headers if x != 0})
    # (Set at the start to keep a thing hidden, cleared by the story: set doesn't mean picked up, so no done mark.)
    hidden_at_start = {args[0] for name, args in walk(data("fielddata/script/scr_seq_release", NEW_GAME_SCRIPT), ops)[0].values()
                       if name == "SetFlag"}
    assert len(hidden_at_start) == 75, len(hidden_at_start)
    done = lambda flag: 0 if flag in hidden_at_start else flag
    areas, people = set(), set()
    for i, head in enumerate(headers):
        if head["place"] == 0 or "UNUSED" in head["name"]:
            continue
        # pokediamond calls the player's own house (the new game starts in it) the rival's, and the other way round.
        where = "" if i in main_headers else head["name"].replace("TWINLEAF_RIVAL", "TWINLEAF_PLAYER").replace("_", " ")
        bg, objects = events(data("fielddata/eventdata/zone_event_release", head["events"]))
        for flag, script in objects:
            if 7000 <= script < 8000 and flag and script - 7000 in balls:
                item, count = balls[script - 7000]
                areas.add(f"{head['place']}|ITEM|{item}|{done(flag)}|{count}|0|{where}")
        for script in bg:
            if 8000 <= script < 8800 and script - 8000 in hidden:
                item, count = hidden[script - 8000]
                areas.add(f"{head['place']}|HIDDEN|{item}|{HIDDEN_FLAGS + script - 8000}|{count}|0|{where}")
        if head["name"] == LOTTERY:
            continue
        for kind, what, flag, count, wanted in handed_over(data("fielddata/script/scr_seq_release", head["scripts"]), ops, trades):
            people.add(f"{head['place']}|{kind}|{what}|{done(flag)}|{count}|{wanted}|{where}")
    people = set(drop_berry_shops(people, items["ITEM_CHERI_BERRY"], items["ITEM_ROWAP_BERRY"]))
    areas = sorted(areas | people, key=lambda l: (int(l.split("|")[0]), l))

    # The Town Map.
    grid = [headers[x]["place"] if x else 0xFFFF for x in grid_headers]
    assert names[grid[26 * 30 + 3]] == "Route 201", names[grid[26 * 30 + 3]]
    fly = asm_bytes(os.path.join(src, "arm9/overlays/66/asm/overlay_66.s"), "ov66_021D990C")
    marks = []
    for i in range(20):
        header, arrival, shape, colour, special, x, y = struct.unpack_from("<IIBBHII", fly, i * 20)
        # (1 = Pal Park, 2 = the Victory Road gate: hidden until arrived at, as in Platinum.)
        marks.append((x + 25, y - 34, shape, colour, arrival, special in (1, 2)))
    assert marks[0][:2] == (46, 155), marks[0]

    head = "// Generated by scripts/gen_dp_world.py from pret/pokediamond - do not edit.\npackage com.pokedaisy.app.companion.data\n\n"
    guide = head + "/** A trainer's defeated flag is this + its id (TrainerFlagSet), and the game completed's (Platinum's numbers both). */\n"
    guide += f"internal const val DP_TRAINER_FLAGS = {TRAINER_FLAGS}\ninternal const val DP_FLAG_GAME_COMPLETED = {GAME_COMPLETED}\n\n"
    guide += kraw("DIAMOND_WILD_RAW", wild["d"], "Diamond's wild Pokémon (scripts/gen_gen4_guide.py's doc has the line formats).") + "\n"
    guide += kraw("PEARL_WILD_RAW", wild["p"], "Pearl's.") + "\n"
    guide += kraw("DP_BOSSES_RAW", bosses, "Diamond / Pearl's gym leaders, Elite Four and champion: key|trainer id|team.") + "\n"
    guide += kraw("DP_AREAS_RAW", areas, "Diamond / Pearl's item balls, hidden items and people by place (GuideAreas.kt's lines).")
    town = head + "/** Each place's name (the location names' lines), by place id: the Town Map's sections. */\n"
    town += "val placeNamesDiamond: Map<Int, String> = mapOf(\n"
    town += "".join(f'    {i} to "{n}",\n' for i, n in sorted(names.items()) if n and i < 200 and "\"" not in n and "$" not in n)
    town += ")\n\n/** The map headers on the main map matrix (the overworld: the player's own position is on the Town Map). */\n"
    town += "val mainMatrixHeadersDiamond: Set<Int> = setOf(\n"
    for i in range(0, len(main_headers), 16):
        town += "    " + ", ".join(str(x) for x in main_headers[i:i + 16]) + ",\n"
    town += ")\n\n/** The Town Map's cursor grid: 30 x 30 blocks, each one's place id as a u16 (FFFF = none), little-endian hex. */\n"
    town += "const val TOWN_MAP_GRID_DIAMOND =\n"
    hexs = "".join(f"{v & 0xFF:02X}{v >> 8:02X}" for v in grid)
    for i in range(0, len(hexs), 120):
        town += f'    "{hexs[i:i + 120]}"' + (" +\n" if i + 120 < len(hexs) else "\n")
    town += "\n/** The Town Map's fly locations ([townMapMarksPlatinum]'s fields). */\nval townMapMarksDiamond: List<TownMapMark> = listOf(\n"
    town += "".join(f"    TownMapMark({x}, {y}, {s}, {c}, {a}, {str(hid).lower()}),\n" for x, y, s, c, a, hid in marks) + ")\n"

    for name, text in (("GuideGen4DiamondGen.kt", guide), ("Gen4TownMapDiamond.kt", town)):
        out = os.path.join(OUT_DIR, name)
        if "--check" in sys.argv:
            if open(out).read() != text:
                sys.exit(f"{out} is stale: run scripts/gen_dp_world.py")
        else:
            open(out, "w").write(text)
    kinds = [l.split("|")[1] for l in areas]
    print("gen_dp_world:", "up to date;" if "--check" in sys.argv else "wrote", f"{len(wild['d'])} / {len(wild['p'])} wild lines, {len(bosses)} bosses,",
          ", ".join(f"{kinds.count(k)} {k}" for k in sorted(set(kinds))), f"{len(main_headers)} main headers")


if __name__ == "__main__":
    main()
