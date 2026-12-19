#!/usr/bin/env python3
"""Drafts a game kit for a ROM hack edited in place from FireRed / LeafGreen / Emerald / Ruby / Sapphire
(docs/game-kits/README.md): the base game's config with the ROM tables the hack moved found for you.

    python3 scripts/kit_draft.py --hack <hack ROM> --retail <the ROM it was made from> --base <config key>
                                 --id <yourname.hack> --title "<Game title>" [--author <you>] [--out <folder>]

A hack edited in place keeps the base game's code where it was, so every place the code points at a table (a word in a
literal pool) sits at the same offset in both ROMs: where the retail ROM holds the base config's address, the hack holds
its own. For each ROM address in the base config (and its Pokedex and GUIDE records), every pool word equal to it in the
retail ROM is read in the hack: all the same and different = moved; mixed = left for you to check; none = not checked.
RAM addresses are kept (a hack edited in place keeps the base game's RAM; check it in the game anyway). Writes kit.toml,
then runs kit_check.py on it.

A rebuilt hack (pokeemerald-expansion, a gcc build of a decompilation) starts from a game the app knows on the same
engine instead, with that game's ROM (kit_move.py's way: the code they share loads the same things):

    python3 scripts/kit_draft.py --hack <hack ROM> --like <the known game's ROM> --base <its config key> --id ... --title ...
"""
import argparse
import os
import struct
import subprocess
import sys

sys.path.insert(0, os.path.dirname(__file__))
import gen_gamedata as g  # noqa: E402
import kit_check  # noqa: E402
import kit_rom  # noqa: E402

ROM_LO, ROM_HI = 0x08000000, 0x09FFFFFF
# The retail games' PC anywhere / FLY / bag USE tables a kit can start from (by the retail ROM's code and revision): an
# in-place hack keeps the code, so the functions stay where they are (the app checks each one's code as the game starts);
# the ROM tables they read (gItems, gSpecials, the Fly list) are looked for like any other.
FIELD_ITEMS = {("BPRE", 1): "FIELD_ITEMS_FIRERED_REV1", ("BPGE", 0): "FIELD_ITEMS_LEAFGREEN_REV0",
               ("BPGE", 1): "FIELD_ITEMS_LEAFGREEN_REV1", ("BPEE", 0): "FIELD_ITEMS_EMERALD"}
MAX_HITS = 256


def resolve(configs, key):
    """A config's fields as set along its base chain (nearest wins): {name: value}."""
    out, chain = {}, []
    c = configs[key]
    while c:
        chain.append(c)
        c = configs.get(c["base"]) if c["base"] else None
    for c in reversed(chain):
        for name, value, *_ in c["entries"]:
            out[name] = value
    return out


def resolve_record(records, name):
    out, chain, r = {}, [], records.get(name)
    while r:
        chain.append(r)
        r = records.get(r["base"]) if r["base"] else None
    for r in reversed(chain):
        for n, v, *_ in r["entries"]:
            out[n] = v
    return out


def pool_index(data):
    """Every aligned u32 that is a ROM address -> its offsets (first 16 MB, where the base game's code is)."""
    idx = {}
    end = min(len(data), 0x1000000) & ~3
    for off in range(0, end, 4):
        w = struct.unpack_from("<I", data, off)[0]
        if ROM_LO <= w <= ROM_HI:
            idx.setdefault(w, []).append(off)
    return idx


def moved(value, idx, hack):
    """(new value | None, why) for a base ROM address."""
    offs = idx.get(value, [])
    if not offs:
        return None, "no pointer to it in the code: not checked"
    seen = [struct.unpack_from("<I", hack, o)[0] for o in offs[:MAX_HITS] if o + 4 <= len(hack)]
    words = set(seen)
    if len(words) == 1:
        w = words.pop()
        return (w, f"moved ({len(offs)} pointers)") if w != value else (None, "kept")
    # Some pointers were reused for other things (the hack's own code over the base's): most of them still agree.
    best = max(words, key=seen.count)
    n = seen.count(best)
    if n * 2 > len(seen) and n >= 2 and ROM_LO <= best <= ROM_HI and best != value:
        return best, f"probably moved ({n} of {len(seen)} pointers): check it"
    return None, f"pointers disagree ({', '.join(hex(w) for w in sorted(words)[:4])}): check it"


PROBABLE = set()


def fields_of(values, idx, hack, report, prefix):
    changes = {}
    for name, v in values.items():
        if isinstance(v, int) and not isinstance(v, bool) and ROM_LO <= v <= ROM_HI:
            new, why = moved(v, idx, hack)
            report.append(f"{prefix}{name} {v:#010x}: {why}" + (f" -> {new:#010x}" if new else ""))
            if new:
                changes[name] = new
                if "probably" in why:
                    PROBABLE.add(prefix + name)
    return changes


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--hack", required=True)
    ap.add_argument("--retail", help="the retail ROM it was edited from")
    ap.add_argument("--like", metavar="ROM", help="or, for a rebuilt hack, the ROM of a game the app knows on the same engine")
    ap.add_argument("--base", required=True, help="the base game's config key (gamedata/gen3/), e.g. firered_rev0, emerald")
    ap.add_argument("--id", required=True)
    ap.add_argument("--title", required=True)
    ap.add_argument("--author", default="Me")
    ap.add_argument("--out", default=".")
    a = ap.parse_args()
    if a.like:
        import kit_update
        text, up = kit_update.like(a.base, a.like, a.hack, a.id, a.title, a.author)
        os.makedirs(a.out, exist_ok=True)
        path = os.path.join(a.out, "kit.toml")
        open(path, "w", encoding="utf-8").write(text)
        print("\n".join(up.report), flush=True)
        print(f"kit_draft: {sum(1 for r in up.report if '->' in r)} moved, {len(up.missing)} to find by hand -> {path}", flush=True)
        subprocess.run([sys.executable, os.path.join(os.path.dirname(__file__), "kit_check.py"), a.out, "--rom", a.hack])
        return
    if not a.retail:
        ap.error("give --retail (a hack edited in place) or --like (a rebuilt one)")
    schema = g.load_schema(g.CONFIG_SCHEMA)
    configs = g.load_configs(schema)
    records = g.load_records()
    if a.base not in configs or a.base in g.blocked_keys(configs):
        sys.exit(f"kit_draft: {a.base!r} isn't a config a kit can build on (gamedata/gen3/)")
    hack, retail = open(a.hack, "rb").read(), open(a.retail, "rb").read()
    if hack[0xAC:0xAF] != retail[0xAC:0xAF]:
        print(f"kit_draft: the hack's code is {hack[0xAC:0xB0]!r}, the retail ROM's {retail[0xAC:0xB0]!r}: is it the right one?")
    idx = pool_index(retail)
    base = resolve(configs, a.base)
    report = []
    top = fields_of({k: v for k, v in base.items() if not isinstance(v, (dict, list))}, idx, hack, report, "")
    subs = {}
    # Retail configs leave these to the retail records the app picks by hash (POKEDEX_FIRERED_REV0 ...): start from those.
    default = {"pokedex": f"POKEDEX_{a.base.upper()}", "guideTables": f"GUIDE_TABLES_{a.base.upper()}"}
    for field in ("pokedex", "guideTables"):
        v = base.get(field)
        name = v if isinstance(v, str) and v != g.NONE else (v.get("base") if isinstance(v, dict) else None)
        if name is None and default[field] in records:
            name = default[field]
            subs[field] = (name, {})
        if name and name in records:
            vals = resolve_record(records, name)
            if isinstance(v, dict):
                vals.update({n: x for n, x, *_ in v["entries"]})
            ch = fields_of(vals, idx, hack, report, f"{field}.")
            if ch or field in subs:
                subs[field] = (name, ch)
    # The item descriptions' table (an inline table with its base address).
    item = base.get("itemDescs")
    if isinstance(item, dict) and isinstance(item.get("base"), int):
        new, why = moved(item["base"], idx, hack)
        report.append(f"itemDescs.base {item['base']:#010x}: {why}" + (f" -> {new:#010x}" if new else ""))
        if new:
            top["itemDescs"] = "{ " + ", ".join(
                f"{k} = " + (f"{new:#010X}".replace("0X", "0x") if k == "base" else
                             f"'{v}'" if isinstance(v, str) else (getattr(v, "raw", None) or str(v)))
                for k, v in item.items()) + " }"
    # The battle buttons' addresses, where the hack's own code has them (EngineSites): the app uses
    # the cursors only when the kit's and the code's agree.
    found = kit_rom.find_globals(hack)
    cursors = [found.get(k, (0,))[0] for k in ("actionCursor", "moveCursor")]
    if all(cursors):
        for k, at in zip(("actionCursor", "moveCursor"), cursors):
            if base.get(k) != at:
                top[k] = at
        report.append(f"battle cursors {cursors[0]:#010x} / {cursors[1]:#010x}: found in the code")
        # gPartyMenu (the POKéMON switch), gEnemyParty (the FOE TEAM, SHINY ODDS) and gBattlerPartyIndexes (who's out).
        for k in ("partyMenu", "enemyParty", "battlerPartyIndexes"):
            if found.get(k, (0,))[0] not in (0, base.get(k)):
                top[k] = found[k][0]
    else:
        report.append("battle cursors: not found in the code (battle picks walk the menus)")
    # PC anywhere / FLY / bag USE: the retail game's tables, with the ROM tables they read followed into the hack.
    field_subs = []
    fi = FIELD_ITEMS.get((retail[0xAC:0xB0].decode("ascii", "replace"), retail[0xBC]))
    if fi is None:
        report.append("fieldItems: no retail PC / FLY / USE table for this base ROM a kit can name (FireRed rev 1, "
                      "LeafGreen, Emerald): find them as docs/game-kits/README.md says")
    elif fi in records:
        vals = resolve_record(records, fi)
        ch = fields_of({k: vals[k] for k in ("items",) if isinstance(vals.get(k), int)}, idx, hack, report, "fieldItems.")
        field_subs.append(("fieldItems", fi, ch))
        for sub in ("fly", "pc"):
            rn = vals.get(sub)
            if isinstance(rn, str) and rn in records:
                rv = resolve_record(records, rn)
                keys = {"fly": ("destinations",), "pc": ("specials",)}[sub]
                ch = fields_of({k: rv[k] for k in keys if isinstance(rv.get(k), int)}, idx, hack, report, f"fieldItems.{sub}.")
                if ch:
                    field_subs.append((f"fieldItems.{sub}", rn, ch))
    f = kit_check.rom_facts(a.hack)
    sha1s = [f["sha1"]] + ([f["game_sha1"]] if f["game_sha1"] != f["sha1"] else [])
    engine = "emerald" if f["code"].startswith(("BPE", "AXV", "AXP")) else "firered"
    lines = ["format = 1", "", "[kit]", f"id = '{a.id}'", f"name = '{a.title}'", f"author = '{a.author}'", "version = 1", "",
             "[game]", f"title = '{a.title}'", f"engine = '{engine}'", f"code = '{f['code']}'",
             "sha1 = [" + ", ".join(f"'{s}'" for s in sha1s) + "]", f"crc32 = '{f['crc32']}'", f"size = {f['size']}", "",
             "# Drafted by scripts/kit_draft.py: the base game's config, with the ROM tables this hack moved. Check every",
             "# part in the game (PARTY, BAG, MAP, DEX, GUIDE) and fix what doesn't read right.",
             "[config]", f"base = '{a.base}'"]
    def line(prefix, k, v):
        text = f"{k} = {v}" if isinstance(v, str) else f"{k} = {v:#010X}".replace("0X", "0x")
        return text + ("  # most pointers say so: check it" if prefix + k in PROBABLE else "")
    lines += [line("", k, v) for k, v in top.items()]
    for field, (name, ch) in subs.items():
        lines += ["", f"[config.{field}]", f"base = '{name}'"] + [line(f"{field}.", k, v) for k, v in ch.items()]
    for field, name, ch in field_subs:
        if field == "fieldItems":
            lines += ["", "# PC anywhere, FLY and bag USE: the retail game's, each function checked by its code when the game starts."]
        lines += ["", f"[config.{field}]", f"base = '{name}'"] + [line(f"{field}.", k, v) for k, v in ch.items()]
    os.makedirs(a.out, exist_ok=True)
    path = os.path.join(a.out, "kit.toml")
    open(path, "w", encoding="utf-8").write("\n".join(lines) + "\n")
    print("\n".join(report), flush=True)
    print(f"kit_draft: {sum(1 for r in report if 'moved' in r)} moved, {sum(1 for r in report if 'check it' in r)} to check "
          f"-> {path}", flush=True)
    subprocess.run([sys.executable, os.path.join(os.path.dirname(__file__), "kit_check.py"), a.out, "--rom", a.hack])


if __name__ == "__main__":
    main()
