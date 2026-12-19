#!/usr/bin/env python3
"""Prints Pokemon Battle Revolution's battle state from a wii_dump `dump` folder or a cut fixture.

The reference for the app's reader (docs/plans/battle-revolution.md, "Battle memory"). Everything is
big-endian and hangs off one static word:

    0x80628890  BattleSystem* (0 outside a battle)
      +0x30       BattleContext*
                    +0x0000  u8 selection state: 1 action menu, 3 move menu, 0x0D the turn playing
                    +0x219C  u8 party slot of each battler [4]
                    +0x2D40  BattleMon[4], 0xC0 each (pokeplatinum's layout)
      +0x68       Party*[4] (one per side): s32 capacity, s32 count, then 6 records of 0xA4
    0x80626E9B  u8 focused button + 1 (the action menu's FIGHT 1 / POKEMON 2 / GIVE IN 3, a move 1-4,
                party slots by id; the party screen's back button 0x1E)
    0x80626EAC  u8 last menu opened (0 action, 5 moves, 0x1E party): stays through the turn

    read_battle.py FOLDER
"""
import struct
import sys
from pathlib import Path

ROOT = 0x80628890
FOCUS = 0x80626E9B
LAST_MENU = 0x80626EAC

# Gen 4 block orders by ((personality & 0x3E000) >> 13) % 24
ORDERS = ["ABCD", "ABDC", "ACBD", "ACDB", "ADBC", "ADCB", "BACD", "BADC", "BCAD", "BCDA", "BDAC", "BDCA",
          "CABD", "CADB", "CBAD", "CBDA", "CDAB", "CDBA", "DABC", "DACB", "DBAC", "DBCA", "DCAB", "DCBA"]


class Ram:
    """A whole dump (mem1.bin + mem2.bin) or a fixture (regions.txt + pieces)."""

    def __init__(self, folder: Path):
        self.pieces = []
        if (folder / "regions.txt").exists():
            for line in (folder / "regions.txt").read_text().split("\n"):
                if line.strip():
                    addr, size, name = line.split()
                    self.pieces.append((int(addr, 0), (folder / name).read_bytes()))
        else:
            self.pieces.append((0x80000000, (folder / "mem1.bin").read_bytes()))
            self.pieces.append((0x90000000, (folder / "mem2.bin").read_bytes()))

    def read(self, addr: int, size: int) -> bytes:
        for base, data in self.pieces:
            if base <= addr and addr + size <= base + len(data):
                return data[addr - base:addr - base + size]
        raise ValueError(f"{addr:#x}+{size:#x} isn't in this dump")

    def u8(self, addr): return self.read(addr, 1)[0]
    def u16(self, addr): return struct.unpack(">H", self.read(addr, 2))[0]
    def u32(self, addr): return struct.unpack(">I", self.read(addr, 4))[0]


def gen4_text(units) -> str:
    out = []
    for c in units:
        if c == 0xFFFF:
            break
        if 0x121 <= c <= 0x12A:
            out.append(chr(ord("0") + c - 0x121))
        elif 0x12B <= c <= 0x144:
            out.append(chr(ord("A") + c - 0x12B))
        elif 0x145 <= c <= 0x15E:
            out.append(chr(ord("a") + c - 0x145))
        else:
            out.append("?")
    return "".join(out)


def battler(ram: Ram, addr: int) -> dict:
    """pokeplatinum's BattleMon, big-endian."""
    r = ram.read(addr, 0xC0)
    return {
        "species": struct.unpack_from(">H", r, 0x00)[0],
        "stats": struct.unpack_from(">5H", r, 0x02),          # Atk, Def, Spe, SpA, SpD
        "moves": struct.unpack_from(">4H", r, 0x0C),
        "stages": list(struct.unpack_from(">8b", r, 0x18)),   # 6 = no change: HP Atk Def Spe SpA SpD Acc Eva
        "types": (r[0x24], r[0x25]),
        "ability": r[0x27],
        "pp": list(r[0x2C:0x30]),
        "level": r[0x34],
        "name": gen4_text(struct.unpack_from(">11H", r, 0x36)),
        "hp": (struct.unpack_from(">i", r, 0x4C)[0], struct.unpack_from(">I", r, 0x50)[0]),
        "personality": hex(struct.unpack_from(">I", r, 0x68)[0]),
        "status": hex(struct.unpack_from(">I", r, 0x6C)[0]),
        "item": struct.unpack_from(">H", r, 0x78)[0],
    }


def party_mon(ram: Ram, addr: int):
    """A Gen 4 Pokemon record, big-endian, blocks in their shuffled order but not encrypted."""
    pid = ram.u32(addr)
    if pid == 0 and ram.u16(addr + 8) == 0:
        return None
    order = ORDERS[((pid & 0x3E000) >> 13) % 24]
    block = {letter: ram.read(addr + 8 + 0x20 * i, 0x20) for i, letter in enumerate(order)}
    return {
        "species": struct.unpack_from(">H", block["A"], 0)[0],
        "item": struct.unpack_from(">H", block["A"], 2)[0],
        "moves": struct.unpack_from(">4H", block["B"], 0),
        "pp": list(block["B"][8:12]),
        "name": gen4_text(struct.unpack_from(">11H", block["C"], 0)),
        "level": ram.u8(addr + 0x8C),
        "hp": (ram.u16(addr + 0x8E), ram.u16(addr + 0x90)),
    }


def read(ram: Ram) -> dict:
    system = ram.u32(ROOT)
    state = {"focus": ram.u8(FOCUS), "last_menu": ram.u8(LAST_MENU), "in_battle": bool(system)}
    if not system:
        return state
    ctx = ram.u32(system + 0x30)
    state["selection"] = ram.u8(ctx)
    state["battlers"] = []
    for i in range(4):
        mon = battler(ram, ctx + 0x2D40 + 0xC0 * i)
        if mon["species"]:
            mon["party_slot"] = ram.u8(ctx + 0x219C + i)
            state["battlers"].append(mon)
    state["parties"] = []
    for side in range(4):
        party = ram.u32(system + 0x68 + 4 * side)
        if not party:
            continue
        count = struct.unpack(">i", ram.read(party + 4, 4))[0]
        state["parties"].append([party_mon(ram, party + 8 + 0xA4 * slot) for slot in range(count)])
    return state


def main() -> None:
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    s = read(Ram(Path(sys.argv[1])))
    print(f"in battle {s['in_battle']}  focus {s['focus']}  last menu {s['last_menu']:#x}"
          + (f"  selection {s['selection']:#x}" if "selection" in s else ""))
    for i, b in enumerate(s.get("battlers", [])):
        print(f"battler {i}: {b}")
    for side, party in enumerate(s.get("parties", [])):
        for slot, mon in enumerate(party):
            print(f"side {side} slot {slot}: {mon}")


if __name__ == "__main__":
    main()
