#!/usr/bin/env python3
"""Where Gen 3 games load their RAM globals, learned from every game we've mapped -> EngineSitesGen.kt.

A hack nobody mapped still runs code we've seen: a rebuild (pokeemerald-expansion, a gcc pokefirered) compiles the
same functions, and where the compiler was the same they come out the same but for what moves: call targets and the
literal pools' words. So each mapped game teaches where its globals are loaded:

  - a site is a `ldr rN, [pc, #imm]` whose pool word is one of the game's known RAM addresses (its gamedata/ config);
  - its fingerprint is a hash of the SITE_BEFORE instructions before it, itself and the SITE_AFTER after, with every
    pc-relative load's offset and every `bl` blanked (what a rebuild moves);
  - a fingerprint is kept when games of at least MIN_FAMILIES different files in gamedata/ load the same global
    there and none loads another.

EngineSites.kt then reads an unknown ROM the same way: every site whose fingerprint is in the table votes for
"this global is my pool word". Holding each game family out and finding its globals from the others (--loo) is how
it was measured; a ROM's answers are still checked live before anything is shown (BEST EFFORT's rules).

Written: 32-bit fingerprints by global. No ROM bytes, no addresses.

Two more teachers, when they're at hand: plain builds of pokeemerald-expansion with their symbols (REFERENCES, under
$EXPANSION_REFS, default ~/Projects/tests/decomps: `make` / `make firered` of a release tag). Their ELFs name every
global, so they also teach ones no config has: gSentPokesToOpponent (EXP SHARE on the newer engine). A missing
reference build is skipped with a note, and the table then knows less: rerun with them before committing it.

    python3 scripts/gen_engine_sites.py [<gba ROM dir>]         write EngineSitesGen.kt
    python3 scripts/gen_engine_sites.py --loo [<gba ROM dir>]   hold each family out, print what the rest finds
    python3 scripts/gen_engine_sites.py --rom <file.gba> [<gba ROM dir>]   what the table finds in one ROM

The dir (default ~/Downloads/Game ROMs & Emulation/gba) holds the ROMs of the games in gamedata/gen3: a ROM is a
config's when it loads (nearly) all of that config's RAM addresses. Rerun after mapping a new game or build, then
3ds/tools/gen_engine_sites.py (the desktop core's copy, pd_engine_sites_gen.h).
"""
import array
import collections
import os
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data/EngineSitesGen.kt"
GEN3 = ROOT / "gamedata/gen3"
DEFAULT_ROMS = "~/Downloads/Game ROMs & Emulation/gba"

SITE_BEFORE, SITE_AFTER = 5, 6
MIN_FAMILIES = 2
MIN_CONFIG_FIELDS = 8      # a config with fewer RAM addresses can't name its ROM
ROM_IS_CONFIGS = 0.9       # ... and a ROM must load this share of them
# A global wins with at least MIN_VOTES sites and this share of its votes (EngineSites.kt has the same numbers).
MIN_VOTES, MIN_SHARE = 2, 0.8
MULT = 1000003

# Reference builds with symbols: (folder under $EXPANSION_REFS, ROM, ELF). Each counts as a family of its own.
REFERENCES = [
    ("pokeemerald-expansion-1.15.2", "pokeemerald.gba", "pokeemerald.elf"),
    ("pokeemerald-expansion", "pokefirered.gba", "pokefirered.elf"),
]
# Their symbols -> the global's name here (a NativeConfig field's, or one of EXTRA_GLOBALS).
SYMBOLS = {
    "gPlayerParty": "playerParty", "gPlayerPartyCount": "playerPartyCount", "gEnemyParty": "enemyParty",
    "gBattleMons": "battleMons", "gBattlerPositions": "battlerPositions", "gBattlersCount": "battlersCount",
    "gBattleTypeFlags": "battleTypeFlags", "gMain": "gMain", "gSaveBlock1Ptr": "saveBlock1Ptr", "gSaveBlock2Ptr": "saveBlock2Ptr",
    "gObjectEvents": "objectEvents", "gMapHeader": "mapHeader", "gBagPockets": "bagPockets",
    "gBattlerControllerFuncs": "battlerControllerFuncs", "gBattlerPartyIndexes": "battlerPartyIndexes",
    "gBattleStruct": "battleStructPtr", "gActionSelectionCursor": "actionCursor", "gMoveSelectionCursor": "moveCursor",
    "gPartyMenu": "partyMenu", "gPokemonStoragePtr": "pokemonStoragePtr",
    "gSentPokesToOpponent": "sentPokesToOpponent",
}


def is_ram(v):
    return 0x02000000 <= v < 0x02040000 or 0x03000000 <= v < 0x03008000


def load_configs():
    """(file stem, config key) -> {field: RAM address}, each config's own lines only (no base)."""
    out = {}
    for f in sorted(list((GEN3 / "hacks").glob("*.toml")) + list((GEN3 / "retail").glob("*.toml")) + list((GEN3 / "ports").glob("*.toml"))):
        key = None
        for line in f.read_text(encoding="utf8").splitlines():
            m = re.match(r"\[config\.([A-Za-z0-9_]+)\]\s*$", line)
            if m:
                key = (f.stem, m.group(1))
                out[key] = {}
                continue
            if line.startswith("["):
                key = None
                continue
            m = re.match(r"([A-Za-z0-9_]+)\s*=\s*(0x[0-9A-Fa-f]+)\b", line)
            if key and m and is_ram(int(m.group(2), 16)):
                out[key][m.group(1)] = int(m.group(2), 16)
    return {k: v for k, v in out.items() if len(v) >= MIN_CONFIG_FIELDS}


def sites(path):
    """Every RAM-loading site of a ROM: (fingerprints, pool words), two parallel lists."""
    data = Path(path).read_bytes()
    n = len(data) & ~3
    h = array.array("H")
    h.frombytes(data[:n])
    w = array.array("I")
    w.frombytes(data[:n])
    if sys.byteorder != "little":
        h.byteswap()
        w.byteswap()
    nh, nw = len(h), len(w)
    hashes, values = [], []
    for i in [i for i, x in enumerate(h) if x & 0xF800 == 0x4800]:
        p = (((i * 2 + 4) & ~3) + (h[i] & 0xFF) * 4) >> 2
        if p >= nw:
            continue
        v = w[p]
        if not is_ram(v) or i < SITE_BEFORE or i + SITE_AFTER >= nh:
            continue
        x = 0
        for k in range(-SITE_BEFORE, SITE_AFTER + 1):
            c = h[i + k]
            top = c & 0xF800
            if top == 0x4800:
                c &= 0xFF00
            elif top == 0xF000 or top == 0xF800:
                c = top
            x = (x * MULT + c + k + 17) & 0xFFFFFFFF
        hashes.append(x)
        values.append(v)
    return hashes, values


def reference_builds():
    """(family, key) -> (ROM path, {field: address}) for the reference builds at hand."""
    import subprocess
    root = Path(os.path.expanduser(os.environ.get("EXPANSION_REFS", "~/Projects/tests/decomps")))
    out = {}
    for folder, rom, elf in REFERENCES:
        if not (root / folder / rom).is_file() or not (root / folder / elf).is_file():
            print(f"  no reference build {folder} under {root}: skipped", file=sys.stderr)
            continue
        fields = {}
        for line in subprocess.run(["nm", str(root / folder / elf)], capture_output=True, text=True).stdout.splitlines():
            p = line.split()
            if len(p) == 3 and p[2] in SYMBOLS and is_ram(int(p[0], 16)):
                fields[SYMBOLS[p[2]]] = int(p[0], 16)
        out[("reference:" + folder, folder)] = (root / folder / rom, fields)
    return out


def learn(rom_dir, configs):
    """ROM path -> ((family, key), {fingerprint: set of fields})."""
    out = {}
    for key, (rom, fields) in reference_builds().items():
        configs[key] = fields
        hashes, values = sites(rom)
        inv = collections.defaultdict(list)
        for f, a in fields.items():
            inv[a].append(f)
        d = collections.defaultdict(set)
        for x, v in zip(hashes, values):
            for f in inv.get(v, ()):
                d[x].add(f)
        out[str(rom)] = (key, d, hashes, values)
        print(f"  {rom.name}: reference build {key[1]} ({len(fields)} symbols)", file=sys.stderr)
    for rom in sorted(Path(rom_dir).glob("*.gba")):
        if rom.stat().st_size < 1 << 20:
            continue
        hashes, values = sites(rom)
        loaded = set(values)
        best = None
        for key in sorted(configs):
            c = configs[key]
            hit = sum(1 for a in c.values() if a in loaded)
            if hit >= ROM_IS_CONFIGS * len(c) and (best is None or hit > best[0]):
                best = (hit, key)
        if best is None:
            continue
        inv = collections.defaultdict(list)
        for f, a in configs[best[1]].items():
            inv[a].append(f)
        d = collections.defaultdict(set)
        for x, v in zip(hashes, values):
            for f in inv.get(v, ()):
                d[x].add(f)
        out[str(rom)] = (best[1], d, hashes, values)
        print(f"  {rom.name}: {best[1][1]} ({best[0]} of {len(configs[best[1]])})", file=sys.stderr)
    return out


def table(learned, without=None):
    """fingerprint -> field, from every family but `without`."""
    families = collections.defaultdict(set)
    fields = collections.defaultdict(set)
    for (key, d, _, _) in learned.values():
        if key[0] == without:
            continue
        for x, fs in d.items():
            families[x].add(key[0])
            fields[x] |= fs
    return {x: next(iter(fs)) for x, fs in fields.items() if len(fs) == 1 and len(families[x]) >= MIN_FAMILIES}


def find(tab, hashes, values):
    """field -> (address, its votes, all votes) for the winners."""
    votes = collections.defaultdict(collections.Counter)
    for x, v in zip(hashes, values):
        f = tab.get(x)
        if f:
            votes[f][v] += 1
    out = {}
    for f, c in votes.items():
        top, n = c.most_common(1)[0]
        total = sum(c.values())
        if n >= MIN_VOTES and n >= MIN_SHARE * total:
            out[f] = (top, n, total)
    return out


def loo(learned, configs):
    by_family = collections.defaultdict(list)
    for rom, (key, *_rest) in learned.items():
        by_family[key[0]].append(rom)
    tot = collections.Counter()
    for fam in sorted(by_family):
        tab = table(learned, without=fam)
        rom = by_family[fam][0]
        key, _, hashes, values = learned[rom]
        got = find(tab, hashes, values)
        good = [f for f, a in configs[key].items() if f in got and got[f][0] == a]
        bad = [f"{f}:{got[f][0]:08X}!={a:08X}" for f, a in configs[key].items() if f in got and got[f][0] != a]
        miss = [f for f in configs[key] if f not in got]
        tot.update(good=len(good), bad=len(bad), miss=len(miss))
        print(f"{fam:24s} {key[1]:28s} good {len(good):2d} bad {len(bad):2d} miss {len(miss):2d}  {' '.join(bad)}  {' '.join(miss)}")
    print(dict(tot))


def write(tab):
    by_field = collections.defaultdict(list)
    for x, f in tab.items():
        by_field[f].append(x)
    lines = [
        "package com.pokedaisy.app.companion.data",
        "",
        "// Generated by scripts/gen_engine_sites.py from the ROMs of the games in gamedata/gen3 - don't edit. 32-bit",
        "// fingerprints of the code that loads each RAM global (8 hex digits each, run together), no ROM bytes.",
        "",
        f"const val ENGINE_SITE_BEFORE = {SITE_BEFORE}",
        f"const val ENGINE_SITE_AFTER = {SITE_AFTER}",
        f"const val ENGINE_SITE_MIN_VOTES = {MIN_VOTES}",
        f"const val ENGINE_SITE_MIN_SHARE = {MIN_SHARE}",
        "",
        "/** RAM global (a NativeConfig field's name) -> its sites' fingerprints, in pieces. */",
        "val ENGINE_SITES: List<Pair<String, List<String>>> = listOf(",
    ]
    for f in sorted(by_field):
        text = "".join(f"{x:08x}" for x in sorted(by_field[f]))
        chunks = [text[i:i + 104] for i in range(0, len(text), 104)]
        lines.append(f'    "{f}" to listOf(')
        lines += [f'        "{c}",' for c in chunks]
        lines.append("    ),")
    lines.append(")")
    OUT.write_text("\n".join(lines) + "\n", encoding="utf8")
    print(f"{OUT.relative_to(ROOT)}: {len(tab)} sites, {len(by_field)} globals", file=sys.stderr)


def main():
    args = sys.argv[1:]
    mode = "write"
    rom = None
    if args and args[0] == "--loo":
        mode, args = "loo", args[1:]
    elif args and args[0] == "--rom":
        mode, rom, args = "rom", args[1], args[2:]
    if args and args[0].startswith("-"):
        sys.exit(__doc__)
    rom_dir = os.path.expanduser(args[0] if args else DEFAULT_ROMS)
    configs = load_configs()
    learned = learn(rom_dir, configs)
    if not learned:
        sys.exit(f"no ROM in {rom_dir} is one of gamedata/gen3's games")
    if mode == "loo":
        loo(learned, configs)
    elif mode == "rom":
        got = find(table(learned), *sites(rom))
        for f in sorted(got):
            a, n, total = got[f]
            print(f"{f} = 0x{a:08X}  # {n} of {total}")
    else:
        write(table(learned))


if __name__ == "__main__":
    main()
