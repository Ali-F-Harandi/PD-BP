#!/usr/bin/env python3
"""A game's trainers, as a game kit reads them: each one's number, name and team's levels, for the kit's boss list
([guide.boss.<name>] in kit.toml: docs/game-kits/README.md's "Its bosses and guide").

    python3 scripts/kit_trainers.py <kit folder> --rom <ROM> [NAME ...]

With names, only the trainers whose name holds one of them. The addresses are the kit's own [config.guideTables] over its
base's, so it also shows whether those are right: names that read as names, levels that rise through the game. In most
Gen 3 games beating trainer n sets flag 0x500 + n; a gym leader's badge has a flag of its own.
"""
import argparse
import os
import struct
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_gamedata as g    # noqa: E402
import kit_update           # noqa: E402

ROM = 0x08000000
DEFAULTS = {"trainerStride": 0x28, "trainerNameOff": 4, "trainerNameLen": 12, "trainerSizeOff": 0x20, "trainerPartyOff": 0x24}
CHARS = {0x00: " ", 0x1B: "é", 0xAB: "!", 0xAC: "?", 0xAD: ".", 0xAE: "-", 0xB3: "'", 0xB4: "'", 0xB5: "♂", 0xB6: "♀", 0xB8: ",",
         0xBA: "/", 0x2D: "&", 0xF0: ":"}
CHARS.update({0xA1 + i: str(i) for i in range(10)})
CHARS.update({0xBB + i: chr(65 + i) for i in range(26)})
CHARS.update({0xD5 + i: chr(97 + i) for i in range(26)})


def decode(b):
    """A Gen 3 string up to its end, or None when it isn't one."""
    out = ""
    for c in b:
        if c == 0xFF:
            break
        if c not in CHARS:
            return None
        out += CHARS[c]
    return out.strip()


def tables(kit_dir, build=None):
    """The kit's config (a build's on top), flat: 'guideTables.trainers' -> address."""
    by = {t["name"]: {k: (v, line) for k, v, _, _, line in t["entries"]} for t in g.read_toml(os.path.join(kit_dir, "kit.toml"))}
    v = kit_update.Values()
    key = by.get("config", {}).get("base", (None,))[0]
    cfg = v.kit(by, "config", v.config(key) if key in v.configs else {})
    return v.kit(by, f"build.{build}.config", cfg) if build else cfg


def trainers(cfg, data):
    """(number, name, [levels]) of each trainer, up to the first record that can't be one."""
    t = {k.split(".", 1)[1]: v for k, v in cfg.items() if k.startswith("guideTables.")}
    at = lambda k: t.get(k) if isinstance(t.get(k), int) else DEFAULTS[k]
    base = t.get("trainers")
    if not isinstance(base, int) or not base:
        sys.exit("kit_trainers: the kit has no [config.guideTables] trainers (a retail base has them as firered_rev0_retail, emerald_retail...)")
    mon = {k.split(".", 1)[1]: v for k, v in t.items() if k.startswith("trainerMon.")}
    strides = t.get("trainerMonStrides") if isinstance(t.get("trainerMonStrides"), list) else None
    stride, n = at("trainerStride"), 0
    while True:
        o = base - ROM + n * stride
        if o < 0 or o + stride > len(data):
            return
        rec = data[o:o + stride]
        name_at = at("trainerNameOff")
        if t.get("trainerNamePtr") is True:
            p = struct.unpack_from("<I", rec, name_at)[0] - ROM
            name = decode(data[p:p + 24]) if 0 <= p < len(data) else None
        else:
            name = decode(rec[name_at:name_at + at("trainerNameLen")])
        size, party = rec[at("trainerSizeOff")] & 0xF, struct.unpack_from("<I", rec, at("trainerPartyOff"))[0] - ROM
        if name is None or party != -ROM and not 0 <= party < len(data):
            return
        levels = []
        if size and party > 0:
            step = mon.get("stride") or (strides[rec[0] & 3] if strides else 16 if rec[0] & 1 else 8)
            level = mon["levelOff"] if mon else 2 + (t.get("trainerMonHeader") or 0)
            levels = [data[party + i * step + level] for i in range(min(size, 6)) if party + i * step + level < len(data)]
        yield n, name, levels
        n += 1


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("kit")
    ap.add_argument("names", nargs="*")
    ap.add_argument("--rom", required=True)
    ap.add_argument("--build", help="a [build.<name>]'s tables")
    a = ap.parse_args()
    found = odd = 0
    for n, name, levels in trainers(tables(a.kit, a.build), open(a.rom, "rb").read()):
        if levels and name and (not a.names or any(x.lower() in name.lower() for x in a.names)):
            print(f"{n:5} {name:14} Lv {', '.join(map(str, levels))}")
            found += 1
            odd += any(not 1 <= x <= 100 for x in levels)
    print(f"kit_trainers: {found} trainers" + ("" if found else ": none by that name, or [config.guideTables] isn't right yet"))
    if odd * 10 > found:
        print(f"kit_trainers: {odd} of them have levels no Pokemon has: this game's teams are laid out its own way "
              "([config.guideTables] trainerMon, trainerMonStrides, trainerMonHeader)")


if __name__ == "__main__":
    main()
