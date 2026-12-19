#!/usr/bin/env python3
"""A kit's [map] for a game on FireRed's region map code that isn't FireRed 1.0 edited in place (those the app reads by
itself): `style = 'firered'` (docs/game-kits/README.md's "Its own region map"), its addresses found by following FireRed
1.0's own into the game (by its code, else by the tables' contents).

    python3 scripts/kit_map.py "My Hack.gba" --from "Pokemon - FireRed Version (USA).gba"

Prints the [map] table, with a comment for each address it couldn't find. Look at the MAP tab in the game before sharing
the kit: a picture of the right shape can still be the wrong one."""
import argparse
import os
import struct
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from kit_move import Mover  # noqa: E402

# RomRegionMap.kt's: where FireRed 1.0's code loads each from (literal pool words).
ONE = {"tiles": 0xC0330, "palette": 0xC02EC, "names": 0xC0C94, "corners": 0xC3D3C, "boxes": 0xC3D38, "regions": 0xC00BC}
LISTS = {"tilemaps": (0xC035C, 0xC0370, 0xC0388, 0xC03A4), "grids": (0xC4194, 0xC419C, 0xC41A4, 0xC41CC)}
ORDER = ("tiles", "palette", "tilemaps", "names", "corners", "boxes", "grids", "regions")
BYTES = {"corners": 4 * 109, "boxes": 4 * 109, "grids": 2 * 22 * 15, "regions": 90}   # the tables compared byte by byte
ROM, ALIKE = 0x08000000, 0.75
SECTIONS, FIRST, REGIONS_START = 109, 0x58, 0x8F


def lz77_size(d, a):
    o = a - 0x08000000
    return struct.unpack_from("<I", d, o)[0] >> 8 if 0 <= o < len(d) - 4 and d[o] == 0x10 else 0


def looks_right(d, key, a):
    """Whether the data at [a] has the shape the app wants of it."""
    o = a - 0x08000000
    if key == "tiles":
        n = lz77_size(d, a)
        return 0 < n <= 0x10000 and n % 32 == 0
    if key == "tilemaps":
        return 600 <= lz77_size(d, a) <= 0x800
    if key == "palette":
        return any(d[o:o + 32]) and all(c < 0x8000 for c in struct.unpack_from("<16H", d, o))
    if key == "names":
        return all(0x08000000 <= p < 0x08000000 + len(d) for p in struct.unpack_from("<8I", d, o))
    if key in ("corners", "boxes"):
        return all(x < 32 and y < 32 for x, y in struct.iter_unpack("<HH", d[o:o + 80]))
    return len(d) > o + 660


def unlz(d, a):
    """The BIOS's LZ77 at [a], unpacked, or None."""
    o, n = a - ROM + 4, lz77_size(d, a)
    out = bytearray()
    try:
        while len(out) < n:
            flags, o = d[o], o + 1
            for bit in range(7, -1, -1):
                if len(out) >= n:
                    break
                if flags >> bit & 1:
                    b, o = d[o] << 8 | d[o + 1], o + 2
                    back = (b & 0xFFF) + 1
                    if back > len(out):
                        return None
                    for _ in range((b >> 12) + 3):
                        out.append(out[-back])
                else:
                    out.append(d[o])
                    o += 1
    except IndexError:
        return None
    return bytes(out[:n])


def alike(a, b):
    return sum(x == y for x, y in zip(a, b)) / max(len(a), len(b), 1)


def by_contents(old, new, key, v):
    """(address, how) of the table in [new] that holds what [old]'s at [v] does, most of it, or (None, why): a rebuilt game
    loads it from code nothing recognises, but kept FireRed's places."""
    if key == "tilemaps":   # packed again by another tool: compared unpacked
        want, size = unlz(old, v), old[v - ROM:v - ROM + 4]
        seen, at = {}, new.find(size)
        while at >= 0:
            got = unlz(new, ROM + at) if at % 4 == 0 else None
            if got and alike(got, want) >= ALIKE:
                seen[ROM + at] = alike(got, want)
            at = new.find(size, at + 1)
    elif key == "names":    # a pointer a place: the strings they lead to
        def strings(d, a, n):
            ps = struct.unpack_from(f"<{n}I", d, a - ROM)
            return [d[p - ROM:p - ROM + 20].split(b"\xff")[0] if ROM <= p < ROM + len(d) else None for p in ps]
        want, seen = strings(old, v, SECTIONS), {}
        for i in (0, 1, 2, 5):
            at = new.find(want[i] + b"\xff")
            while at >= 0:
                w = new.find(struct.pack("<I", ROM + at))
                while w >= 0:
                    a = ROM + w - 4 * i
                    if w % 4 == 0 and a >= ROM and a not in seen and w + 4 * SECTIONS < len(new):
                        share = sum(x == y for x, y in zip(strings(new, a, SECTIONS), want)) / SECTIONS
                        if share >= 0.5:
                            seen[a] = share
                    w = new.find(struct.pack("<I", ROM + at), w + 1)
                at = new.find(want[i] + b"\xff", at + 1)
    elif key in BYTES:
        want, seen = old[v - ROM:v - ROM + BYTES[key]], {}
        for k in range(0, len(want) - 12, 4):
            bit = want[k:k + 12]
            if len(set(bit)) < 5:
                continue
            at = new.find(bit)
            while at >= 0:
                a = at - k
                if a >= 0 and ROM + a not in seen:
                    share = alike(new[a:a + len(want)], want)
                    if share >= ALIKE:
                        seen[ROM + a] = share
                at = new.find(bit, at + 1)
    else:
        return None, "nothing like it in the ROM"
    best = sorted(seen, key=seen.get, reverse=True)
    if not best or len(best) > 1 and seen[best[0]] == seen[best[1]]:
        return None, "its contents are in the ROM more than once" if best else "nothing like it in the ROM"
    return best[0], "by its contents"


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("rom")
    ap.add_argument("--from", dest="base", required=True, help="English FireRed 1.0 (rev 0), or a hack of it")
    a = ap.parse_args()
    old, new = (open(p, "rb").read() for p in (a.base, a.rom))
    if old[0xAC:0xB0] != b"BPRE" or old[0xBC] == 1:
        sys.exit("kit_map: --from should be English FireRed 1.0 (rev 0)")
    mover = Mover(old, new)
    found, missing = {}, []

    def follow(key, lit):
        v = struct.unpack_from("<I", old, lit)[0]
        at, how = mover.move(v)
        if at is not None and looks_right(new, key, at):
            return at
        near, why = by_contents(old, new, key, v)
        if near is not None:
            return near
        how = f"{how}; {why}"
        missing.append(f"# Not found, find it by hand: {key} (FireRed 1.0's is {v:#010x}): {how if at is None else 'what is there has another shape'}")
        return None

    for k, lit in ONE.items():
        found[k] = follow(k, lit)
    for k, lits in LISTS.items():
        xs = [follow(k, x) for x in lits]
        found[k] = None if None in xs else xs
    print("[map]\nstyle = 'firered'")
    for k in ORDER:
        x = found[k]
        if x is not None:
            print(f"{k} = " + ("[" + ", ".join(f"{v:#010x}" for v in x) + "]" if isinstance(x, list) else f"{x:#010x}"))
    print(f"regionsStart = {REGIONS_START:#x}   # FireRed's; 0x100 when every place is on the first screen")
    print(f"first = {FIRST:#x}           # the first place's id, and how many there are: FireRed's\nsections = {SECTIONS}")
    for m in dict.fromkeys(missing):
        print(m)
    sys.exit(1 if missing else 0)


if __name__ == "__main__":
    main()
