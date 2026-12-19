#!/usr/bin/env python3
"""The MISSIONS tab for the games with the expansion's quest menu (QuestMenu_GetSetQuestState; Lazarus, Super Mariomon):
writes gamedata/gen3/records/missions_quest_menu.toml from the player's ROMs - addresses only, never the games' text.

For each ROM it finds, and checks:
- the quest table: 28-byte records (name, text, text once done, place, sprite u16, kind u8, sub-quests, their count),
  the first one named as below; the count is where a record stops having a name;
- the state bits' places in SaveBlock2: the two small constants the quest menu's code adds to gSaveBlock2Ptr next to
  the table's uses (five bits a quest first, then one a sub-quest), the first leaving room for count x 5 bits;
- the game's "Return to {FD}03 to recieve your reward!" line.

Checked headless on Lazarus's late save (docs/plans/missions-tab.md): the game's own QuestMenu_GetSetQuestState called for
every quest agrees with these bits (0 unlocked, 1 active, 2 reward, 3 done).

  python3 scripts/gen_quest_menu_missions.py "<ROMs folder>"            # writes the records
  python3 scripts/gen_quest_menu_missions.py "<ROMs folder>" --check    # fails if they're stale
"""
import collections
import os
import struct
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "gamedata", "gen3", "records", "missions_quest_menu.toml")
ROM = 0x08000000

# (record name, file, gSaveBlock2Ptr (the game's config), the first quest's name)
GAMES = [
    ("MISSIONS_LAZARUS", "Pokemon Lazarus (v2.0).gba", 0x03003668, "Find Pokédex"),
    ("MISSIONS_MARIOMON_V1_5_2", "Super Mariomon (v1.5.2 Anniversary).gba", 0x03004BD0, "TOADETTE's Battle School"),
    ("MISSIONS_MARIOMON_V1_5_1", "Super Mariomon (v1.5.1 Anniversary).gba", 0x03004BD0, "TOADETTE's Battle School"),
    ("MISSIONS_MARIOMON_V1_4_2", "Super Mariomon (v1.4.2).gba", 0x03004BD0, "TOADETTE's Battle School"),
    ("MISSIONS_MARIOMON_V1_3", "Super Mariomon (v1.3).gba", 0x03004BD0, "TOADETTE's Battle School"),
    ("MISSIONS_MARIOMON_V1_2_2", "Super Mariomon (v1.2.2).gba", 0x03004BD0, "TOADETTE's Battle School"),
    ("MISSIONS_MARIOMON_V1_2_1", "Super Mariomon (v1.2.1).gba", 0x03004BD0, "TOADETTE's Battle School"),
]

CHARS = {" ": 0x00, "é": 0x1B, "!": 0xAB, "?": 0xAC, ".": 0xAD, "-": 0xAE, "'": 0xB4, ",": 0xB8}
for i, ch in enumerate("ABCDEFGHIJKLMNOPQRSTUVWXYZ"):
    CHARS[ch] = 0xBB + i
for i, ch in enumerate("abcdefghijklmnopqrstuvwxyz"):
    CHARS[ch] = 0xD5 + i
for i, ch in enumerate("0123456789"):
    CHARS[ch] = 0xA1 + i


def enc(s): return bytes(CHARS[c] for c in s)
def u32(b, o): return struct.unpack_from("<I", b, o)[0]
def fail(msg): sys.exit(f"gen_quest_menu_missions: {msg}")


def find(rom, sb2, first):
    n = len(rom)
    def in_rom(p): return ROM <= p < ROM + n
    s = rom.find(enc(first) + b"\xff")
    if s < 0:
        fail(f"no quest named {first!r}")
    p = struct.pack("<I", ROM + s)
    table = None
    i = rom.find(p)
    while i != -1:
        if i % 4 == 0 and in_rom(u32(rom, i + 4)) and in_rom(u32(rom, i + 8)):
            table = i
            break
        i = rom.find(p, i + 1)
    if table is None:
        fail(f"no table starts with {first!r}")
    count = 0
    while in_rom(u32(rom, table + 28 * count)):
        count += 1
    refs = []
    q = struct.pack("<I", ROM + table)
    j = rom.find(q)
    while j != -1:
        refs.append(j)
        j = rom.find(q, j + 1)
    offs = collections.Counter()
    for a in range((min(refs) - 0x1800) & ~3, max(refs) + 0x1800, 4):
        if u32(rom, a) == sb2:
            for o in (u32(rom, a - 4), u32(rom, a + 4)):
                if 0x100 <= o < 0x1000:
                    offs[o] += 1
    pair = sorted(o for o, _ in offs.most_common(2))
    if len(pair) != 2 or pair[1] - pair[0] < (count * 5 + 7) // 8:
        fail(f"the state bits' places don't add up: {offs}")
    reward = rom.find(enc("Return to ") + b"\xfd\x03")
    if reward < 0:
        fail("no reward line")
    return table, count, pair[0], pair[1], reward


def main():
    if len(sys.argv) < 2:
        fail(__doc__)
    folder = sys.argv[1]
    out = [
        "# The MISSIONS tab's quest menu tables (Missions.kt's LAYOUT_QUEST_MENU, docs/plans/missions-tab.md): written by",
        "# scripts/gen_quest_menu_missions.py from the players' ROMs - addresses only, the text is read from the ROM.",
    ]
    for name, file, sb2, first in GAMES:
        rom = open(os.path.join(folder, file), "rb").read()
        table, count, quests, subs, reward = find(rom, sb2, first)
        out += [
            "",
            f"# {file}: {count} quests.",
            f"[record.{name}]",
            "schema = 'gen3_missions'",
            f"table = 0x{ROM + table:08X}",
            f"maxCount = {count}",
            "layout = 1",
            f"rewardText = 0x{ROM + reward:08X}",
            f"questBitsOff = 0x{quests:X}",
            f"subBitsOff = 0x{subs:X}",
        ]
        print(f"{file}: {count} quests, bits +0x{quests:X} / +0x{subs:X}")
    text = "\n".join(out) + "\n"
    if "--check" in sys.argv:
        if not os.path.exists(OUT) or open(OUT, encoding="utf-8").read() != text:
            fail(f"{OUT} is stale: rerun without --check")
        return
    open(OUT, "w", encoding="utf-8").write(text)


if __name__ == "__main__":
    main()
