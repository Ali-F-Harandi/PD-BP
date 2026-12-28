#!/usr/bin/env python3
"""NO HMS NEEDED on the Gen 4 DS carts that aren't the US ones -> pk_nds_hm_ports_gen.h.

pk_nds_call.cpp has the helper's table (HmFns) for US Platinum rev 1 and US HeartGold / SoulSilver: the game's two party
move checks, the seven routines the helper calls and each one's first word. Every other build of those games has the same
two checks, byte for byte but for their calls, and what they call is what the helper calls. So for each cart in the
folder:

  - each US check is looked for in the cart's ARM9 with its `bl`s left open: one place, or the cart is left out;
  - the cart's seven routines are read from the calls at the same places in its copy of the checks (every one of the
    seven is called from one of the two);
  - a cart whose addresses are the US table's needs nothing more; the others get a table of their own here, with the
    checks' first 16 bytes and the seven first words read from that cart.

Carts with the same addresses and words share a table. The native side picks the table whose seven words are in the
game's memory (pk_nds_call_hm_free), so nothing is keyed by game code there; DsHmFree.CARTS lists the carts (printed here:
keep the two in step). Hacks are left out by name (DsRetailCode proves those against their retail cart).

    python3 scripts/gen_ds_hm_ports.py [<nds ROM dir>]          write the header, print the carts
    python3 scripts/gen_ds_hm_ports.py --check [<nds ROM dir>]  fail if the header is stale (needs the carts)

Facts only: addresses and code words of the player's own carts' code, no ROM bytes beyond 16 per hooked routine (as the
US tables have).
"""
import importlib.util
import struct
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "shared/src/commonMain/cpp/nds/pk_nds_hm_ports_gen.h"
DEFAULT_DIR = Path.home() / "Downloads/Game ROMs & Emulation/nds"

spec = importlib.util.spec_from_file_location("retail_code", ROOT / "scripts/gen_ds_retail_code.py")
retail_code = importlib.util.module_from_spec(spec)
spec.loader.exec_module(retail_code)
Cart = retail_code.Cart

# The US tables (pk_nds_call.cpp's PLATINUM_HM / HEARTGOLD_HM): the cart, the seven routines in PkNdsHm's order, the two
# checks (Party_HasMonWithMove's, the script command's).
FNS = ("getCount", "getMon", "getValue", "getParty", "readHalf", "getVarPtr", "tryGetVar")
BASES = {
    "PLATINUM": ("CPUE", 1, (0x0207A0F9, 0x0207A0FD, 0x02074471, 0x0207A269, 0x0203E839, 0x0203F119, 0x0203F151),
                 (0x020549A0, 0x0204D2D8), ("CPU",)),
    "HEARTGOLD": ("IPKE", 0, (0x02074641, 0x02074645, 0x0206E541, 0x02074905, 0x0203FE2D, 0x02040375, 0x020403AD),
                  (0x020542E8, 0x0204D3CC), ("IPK", "IPG")),
}
# File names of hacks on a retail header: not these carts.
HACKS = ("Renegade", "Sacred", "Storm", "Heartfelt", "Following", "Origin", "Redux", "Reforged")


def halves(data, o, n):
    return list(struct.unpack_from("<%dH" % n, data, o))


def call_at(h, i, addr):
    """Where the `bl` / `blx` at halfword i of a routine at addr goes, or None."""
    if i + 1 < len(h) and h[i] & 0xF800 == 0xF000 and h[i + 1] & 0xF800 in (0xF800, 0xE800):
        hi = h[i] & 0x7FF
        if hi & 0x400:
            hi -= 0x800
        t = addr + 2 * i + 4 + (hi << 12) + ((h[i + 1] & 0x7FF) << 1)
        return t & ~3 if h[i + 1] & 0xF800 == 0xE800 else t
    return None


def routine(cart, addr):
    """A routine's halfwords: to the next `push {.., lr}` on a word."""
    ram, data = cart.regions[-1]
    o, n = addr - ram, 2
    while n < 0x80 and not ((o + 2 * n) % 4 == 0 and data[o + 2 * n + 1] == 0xB5):
        n += 1
    return halves(data, o, n)


def calls(h, addr):
    out, i = {}, 0
    while i < len(h):
        t = call_at(h, i, addr)
        if t is None:
            i += 1
        else:
            out[i] = t
            i += 2
    return out


def find(cart, pattern, open_at):
    """Where `pattern` is in the cart's ARM9 with its calls left open."""
    ram, data = cart.regions[-1]
    n, hits = len(pattern), []
    first = struct.pack("<H", pattern[0])
    o = data.find(first)
    while 0 <= o <= len(data) - 2 * n:
        if o % 4 == 0:
            h, i, ok = halves(data, o, n), 0, True
            while i < n and ok:
                if i in open_at:
                    ok = call_at(h, i, 0) is not None
                    i += 2
                else:
                    ok = h[i] == pattern[i]
                    i += 1
            if ok:
                hits.append(ram + o)
        o = data.find(first, o + 1)
    return hits


def read_carts(rom_dir):
    """(base, code, rev, file name) -> (the seven routines, the two checks) for every cart whose checks are found once."""
    carts = {}
    for path in sorted(Path(rom_dir).glob("*.nds")):
        if any(x in path.name for x in HACKS):
            continue
        try:
            cart = Cart(path)
        except Exception:
            continue
        carts[path.name] = cart
    out = {}
    for base, (us_code, us_rev, us_fns, us_sites, prefixes) in BASES.items():
        us = next((c for c in carts.values() if c.code == us_code and c.rev == us_rev), None)
        if us is None:
            sys.exit(f"the US cart {us_code} rev {us_rev} isn't in the folder")
        name_of = {a & ~1: n for a, n in zip(us_fns, FNS)}
        patterns = []
        for site in us_sites:
            h = routine(us, site)
            patterns.append((h, calls(h, site)))
        for name, cart in carts.items():
            if cart.code[:3] not in prefixes:
                continue
            ram, data = cart.regions[-1]
            fns, sites, ok = {}, [], True
            for h, cs in patterns:
                hits = find(cart, h, cs)
                if len(hits) != 1:
                    ok = False
                    break
                sites.append(hits[0])
                mine = halves(data, hits[0] - ram, len(h))
                for i, target in cs.items():
                    n = name_of.get(target)
                    if n is not None:
                        fns.setdefault(n, set()).add(call_at(mine, i, hits[0]) | 1)
            if not ok or any(len(fns.get(n, ())) != 1 for n in FNS):
                print(f"  left out: {name} ({cart.code} rev {cart.rev}): the checks aren't there once")
                continue
            words = lambda a, k: tuple(retail_code.u32(data, (a & ~1) - ram + 4 * i) for i in range(k))
            table = (tuple(next(iter(fns[n])) for n in FNS), tuple(sites),
                     tuple(words(s, 4) for s in sites), tuple(words(next(iter(fns[n])), 1)[0] for n in FNS))
            out[(base, cart.code, cart.rev, name)] = table
    return out


def render(found):
    us = {}
    groups = {}
    for (base, code, rev, name), table in found.items():
        if (code, rev) == BASES[base][:2]:
            us[base] = table
    for (base, code, rev, name), table in sorted(found.items()):
        if table == us[base]:
            continue
        groups.setdefault((base, table), []).append(f"{code} rev {rev}")
    lines = [
        "// Generated by scripts/gen_ds_hm_ports.py from the carts' own code - don't edit by hand.",
        "// NO HMS NEEDED's tables for the Gen 4 carts whose routines aren't where the US carts have them (the carts with",
        "// the US addresses use PLATINUM_HM / HEARTGOLD_HM as they are). Included by pk_nds_call.cpp after HmFns.",
        "#pragma once",
        "",
    ]
    names = {"PLATINUM": [], "HEARTGOLD": []}
    for (base, table), carts in groups.items():
        fns, sites, origs, words = table
        ident = f"{base}_HM_PORT_{len(names[base])}"
        names[base].append(ident)
        lines.append(f"// {', '.join(sorted(set(carts)))}")
        lines.append(f"static const HmFns {ident} = {{")
        lines.append("    {")
        lines.append("        " + ", ".join(f"0x{a:08X}" for a in fns) + ",")
        lines.append(f"        {base}_HM.hm.offFieldSystem, {base}_HM.hm.offSaveData, {base}_HM.hm.pEgg, {base}_HM.hm.pMove1, {base}_HM.hm.none, {base}_HM.hm.gen5,")
        lines.append(f"        {{{base}_HMS}},")
        lines.append("    },")
        lines.append("    {")
        for site, orig, which in zip(sites, origs, ("PK_NDS_HM_HAS_MOVE", "PK_NDS_HM_SCRIPT")):
            lines.append(f"        {{0x{site:08X}, {which}, {{" + ", ".join(f"0x{w:08X}" for w in orig) + "}},")
        lines.append("    },")
        lines.append("    {" + ", ".join(f"{{0x{a & ~1:08X}, 0x{w:08X}}}" for a, w in zip(fns, words)) + "},")
        lines.append("};")
        lines.append("")
    for base in ("PLATINUM", "HEARTGOLD"):
        lines.append(f"static const HmFns* const {base}_HM_PORTS[] = {{" + ", ".join(f"&{n}" for n in names[base]) + (", " if names[base] else "") + "nullptr};")
    return "\n".join(lines) + "\n"


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    rom_dir = Path(args[0]) if args else DEFAULT_DIR
    found = read_carts(rom_dir)
    text = render(found)
    if "--check" in sys.argv:
        if not OUT.exists() or OUT.read_text() != text:
            sys.exit(f"{OUT.relative_to(ROOT)} is stale: run scripts/gen_ds_hm_ports.py")
        print("up to date")
        return
    OUT.write_text(text)
    print(f"{OUT.relative_to(ROOT)}: written")
    print("DsHmFree.CARTS (Gen 4):")
    print("  " + ", ".join(f'"{code}" to {rev}' for (base, code, rev, name) in sorted(found, key=lambda k: (k[0] != "PLATINUM", k[1], k[2]))))


if __name__ == "__main__":
    main()
