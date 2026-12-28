#!/usr/bin/env python3
"""The retail Diamond / Pearl / Platinum / HeartGold / SoulSilver carts' ball throw, fingerprinted -> DsCatchCodeGen.kt.

The CATCH line on the DS games works a throw out by the retail rules (Gen4CatchRules.kt), so it's offered only where the
running game's throw is the retail one: DsCatchCode.kt checks it in RAM while the battle overlay is loaded, against what
this writes. Per cart: the routine that counts the ball's shakes (pokeplatinum's BattleScript_CalcCatchShakes in overlay
16, pokeheartgold's BattleSystem_CalculateBallShakes in overlay 12) from its `push` to the end of its last literal pool,
and the tables it reads (the basic balls' multipliers, the Safari Zone's stages, HeartGold's Moon Ball species), each as
`address:length:crc32` in RAM. A hack on a retail header that changed any of it, or moved it, gets no line. CRCs and
addresses only.

    python3 scripts/gen_ds_catch_code.py [<nds ROM dir>]

The routine is the one whose literal pool ends in the hardware square root's registers and 0xFFFF0 (65535 << 4); its
tables are the pool's pointers into the overlay, checked against the decomps' values. Every cart of CARTS in the dir is
read (default ~/Downloads/Game ROMs & Emulation/nds); a missing one is reported and left out (it gets no line).
"""
import os
import struct
import sys
import zlib
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from gen_ds_retail_code import Cart, u32  # noqa: E402

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data/DsCatchCodeGen.kt"
DEFAULT_ROMS = "~/Downloads/Game ROMs & Emulation/nds"

PLATINUM = ["Pokemon - Platinum Version (USA).nds", "Pokemon - Platinum Version (USA) (Rev 1).nds",
            "Pokemon - Platinum Version (Europe) (Rev 10).nds", "Pokemon - Version Platine (France).nds",
            "Pokemon - Edicion Platino (Spain).nds", "Pokemon - Platin Edition (Germany).nds",
            "Pokemon - Versione Platino (Italy).nds"]
# Diamond / Pearl's is Platinum's routine compiled again, in overlay 11 (the same arithmetic, tables and context offsets,
# compared instruction by instruction with the US Platinum's): the same family. The Japanese Diamond / Pearl's comes from
# another compiler and hasn't been compared that way, so they aren't here and get no line.
DIAMOND = ["Pokemon - Diamond Version (USA) (Rev 5).nds", "Pokemon - Pearl Version (USA) (Rev 5).nds",
           "Pokemon - Diamond Version (Europe) (Rev 5).nds", "Pokemon - Pearl Version (Europe) (Rev 5).nds",
           "Pokemon - Versione Diamante (Italy) (Rev 5).nds", "Pokemon - Versione Perla (Italy) (Rev 5).nds",
           "Pokemon - Version Diamant (France) (Rev 5).nds", "Pokemon - Version Perle (France) (Rev 5).nds",
           "Pokemon - Edicion Diamante (Spain) (Rev 5).nds", "Pokemon - Edicion Perla (Spain) (Rev 5).nds",
           "Pokemon - Diamant-Edition (Germany) (Rev 5).nds", "Pokemon - Perl-Edition (Germany) (Rev 5).nds",
           "Pocket Monsters DP - Dialga (Korea).nds", "Pocket Monsters DP - Palkia (Korea).nds"]
HEARTGOLD = [
    "Pokemon - HeartGold Version (USA).nds", "Pokemon - SoulSilver Version (USA).nds",
    "Pokemon - HeartGold Version (Europe) (Rev 10).nds", "Pokemon - SoulSilver Version (Europe) (Rev 10).nds",
    "Pokemon - Version Or HeartGold (France).nds", "Pokemon - Version Argent SoulSilver (France).nds",
    "Pokemon - Goldene Edition HeartGold (Germany).nds", "Pokemon - Silberne Edition SoulSilver (Germany).nds",
    "Pokemon - Edicion Oro HeartGold (Spain) [b].nds", "Pokemon - Edicion Plata SoulSilver (Spain).nds",
    "Pokemon - Versione Oro HeartGold (Italy).nds", "Pokemon - Versione Argento SoulSilver (Italy).nds",
    "Pocket Monsters - HeartGold (Japan).nds", "Pocket Monsters - SoulSilver (Japan).nds",
    "Pocket Monsters - HeartGold (Korea).nds", "Pocket Monsters - SoulSilver (Korea).nds",
]
SAFARI = bytes([10, 40, 10, 35, 10, 30, 10, 25, 10, 20, 10, 15, 10, 10, 15, 10, 20, 10, 25, 10, 30, 10, 35, 10, 40, 10])
MOON = struct.pack("<14H", 29, 30, 31, 32, 33, 34, 173, 35, 36, 174, 39, 40, 300, 301)
# family -> (battle overlay, the tables the routine points at in address order)
FAMILIES = {
    "PLATINUM": (16, [bytes([20, 15, 10, 15]), SAFARI]),
    "HEARTGOLD": (12, [bytes([20, 15, 10, 15]), SAFARI, MOON]),
}
POOL_END = [0x040002B0, 0x040002B8, 0x040002B4, 0x000FFFF0]


def windows(cart, family):
    overlay, tables = FAMILIES[family]
    if cart.code[:3] in ("ADA", "APA"):
        overlay = 11
    ram, data = cart.regions[overlay]
    ends = [i for i in range(16, len(data) - 3, 4) if [u32(data, i - 12 + 4 * k) for k in range(4)] == POOL_END]
    if len(ends) != 1:
        sys.exit(f"{cart.code} rev {cart.rev}: {len(ends)} shake routines in overlay {overlay}")
    end = ends[0] + 4
    start = ends[0] - 12
    while data[start + 1] not in (0xB5, 0xB4):   # back to the routine's push (its only one)
        start -= 2
    pointers = sorted({p & ~1 for p in (u32(data, o) for o in range(start & ~3, end, 4))
                       if ram <= p < ram + len(data) and not ram + start <= p < ram + end})
    pointers = [p for p in pointers if p - 1 not in pointers]
    if len(pointers) != len(tables):
        sys.exit(f"{cart.code} rev {cart.rev}: the routine points at {len(pointers)} tables, not {len(tables)}")
    out = [(ram + start, end - start, zlib.crc32(data[start:end]))]
    for p, want in zip(pointers, tables):
        got = data[p - ram:p - ram + len(want)]
        if got != want:
            sys.exit(f"{cart.code} rev {cart.rev}: the table at {p:08X} isn't the retail one")
        out.append((p, len(want), zlib.crc32(got)))
    return out


def main():
    rom_dir = Path(os.path.expanduser(sys.argv[1] if len(sys.argv) > 1 else DEFAULT_ROMS))
    found = {}   # (family, windows) -> carts
    for family, names in (("PLATINUM", PLATINUM), ("PLATINUM", DIAMOND), ("HEARTGOLD", HEARTGOLD)):
        for name in names:
            if not (rom_dir / name).is_file():
                print(f"missing, left out: {name}", file=sys.stderr)
                continue
            cart = Cart(rom_dir / name)
            key = (family, tuple(windows(cart, family)))
            found.setdefault(key, []).append(f"{cart.code} rev {cart.rev}")
    lines = [
        "package com.pokedaisy.app.companion.data",
        "",
        "// Generated by scripts/gen_ds_catch_code.py from the retail carts - don't edit.",
        "// Per cart: its ball throw's `address:length:crc32` windows in RAM (hex). No code.",
        "",
        "internal val DS_CATCH_CODE: List<DsCatchCart> = listOf(",
    ]
    for (family, wins), carts in found.items():
        text = ",".join(f"{a:x}:{n:x}:{c:08x}" for a, n, c in wins)
        lines.append(f'    DsCatchCart(CatchFamily.{family}, "{text}"), // {", ".join(carts)}')
        print(f"{family}: {', '.join(carts)}", file=sys.stderr)
    lines.append(")")
    OUT.write_text("\n".join(lines) + "\n", encoding="utf8")


if __name__ == "__main__":
    main()
