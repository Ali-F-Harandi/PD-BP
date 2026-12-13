#!/usr/bin/env python3
"""Cuts a Pokemon Battle Revolution battle fixture out of a wii_dump `dump` folder.

A whole dump is 88 MB (MEM1 + MEM2), so a fixture keeps only what the battle reads follow
(docs/plans/battle-revolution.md, "Battle memory"): the static bytes around the root and the menu
focus, the battle system, the battle context and the four parties. Each piece is
`<address>.bin` (big-endian, as the game sees it), listed in `regions.txt` as `ADDRESS SIZE FILE`.
No game code is kept.

    cut_fixture.py DUMP_DIR OUT_DIR
"""
import struct
import sys
from pathlib import Path

ROOT = 0x80628890          # BattleSystem*, 0 outside a battle
PARTY_SCREEN = (0x804FE3C0, 0x40)  # the party screen's flag (0x804FE3D4: 1 while its list is up, a faint's too)
STATIC = (0x80626E80, 0x1A40)  # the menu focus byte (0x80626E9B), last menu (0x80626EAC), the root
SYSTEM_SIZE = 0x100
CONTEXT_SIZE = 0x3140      # battlers at +0x2D40, 4 x 0xC0; partyOrder[4][6] at +0x312C
PARTY_SIZE = 8 + 6 * 0xA4  # capacity, count, six records


class Ram:
    def __init__(self, folder: Path):
        self.mem1 = (folder / "mem1.bin").read_bytes()
        self.mem2 = (folder / "mem2.bin").read_bytes()

    def read(self, addr: int, size: int) -> bytes:
        if 0x80000000 <= addr < 0x80000000 + len(self.mem1):
            return self.mem1[addr - 0x80000000:addr - 0x80000000 + size]
        if 0x90000000 <= addr < 0x90000000 + len(self.mem2):
            return self.mem2[addr - 0x90000000:addr - 0x90000000 + size]
        raise ValueError(f"{addr:#x} is outside MEM1 / MEM2")

    def u32(self, addr: int) -> int:
        return struct.unpack(">I", self.read(addr, 4))[0]


def main() -> None:
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    ram = Ram(Path(sys.argv[1]))
    out = Path(sys.argv[2])
    out.mkdir(parents=True, exist_ok=True)
    system = ram.u32(ROOT)
    if not system:
        sys.exit("not in a battle: the root is 0")
    regions = [PARTY_SCREEN, STATIC, (system, SYSTEM_SIZE), (ram.u32(system + 0x30), CONTEXT_SIZE)]
    for side in range(4):
        party = ram.u32(system + 0x68 + 4 * side)
        if party:
            regions.append((party, PARTY_SIZE))
    lines = []
    for addr, size in regions:
        name = f"{addr:08x}.bin"
        (out / name).write_bytes(ram.read(addr, size))
        lines.append(f"{addr:#010x} {size:#x} {name}")
    (out / "regions.txt").write_text("\n".join(lines) + "\n")
    print("\n".join(lines))


if __name__ == "__main__":
    main()
