#!/usr/bin/env python3
"""The MISSIONS tab for the games whose quest lists are records with an unlock flag and a done flag (Missions.kt's
LAYOUT_FLAG_QUESTS): Odyssey's START > QUESTS side quests, Rhythm's Quest Menu (main, daily and raid quests). Writes
gamedata/gen3/records/missions_flag_quests.toml from the player's ROMs - addresses only, never the games' text.

- Odyssey v4.1.1: 16-byte records (name, text, unlock flag, done flag, the person shown), found by the first one
  ("Talk to me!"). Its first page lists the open ones, SELECT's red page the done ones (the odyssey_quests fixture).
- Rhythm v1.4.0 / v1.6.0 / v1.7.1: three lists of 20-byte records (unlock flag, done flag, a third flag, name, text, 0), found
  through the table of the three lists' addresses that the first one's (Crimescene's) record starts; their headings are
  the game's own "Main Quests" / "Daily Quests" / "Raid Quests" (a pointer list). Checked headless on the user's save:
  Main lists Crimescene, Daily Pokemart Lottery and A Mysterious Man, Raid ten Team up! (unlock flag set, done not).

Both are CFRU over FireRed: flags 0x900 and up at a fixed EWRAM block (the game's GetFlagPointer, 0x0806E5C1, asked
headless: Odyssey 0x0202652C, Rhythm 0x0203B174), the rest SaveBlock1's (+0xEE0).

  python3 scripts/gen_flag_quest_missions.py "<ROMs folder>"           # writes the records
  python3 scripts/gen_flag_quest_missions.py "<ROMs folder>" --check   # fails if they're stale
"""
import os
import struct
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "gamedata", "gen3", "records", "missions_flag_quests.toml")
ROM = 0x08000000
CHARS = {" ": 0x00, "é": 0x1B, "!": 0xAB, "?": 0xAC, ".": 0xAD, "'": 0xB4}
for i, ch in enumerate("ABCDEFGHIJKLMNOPQRSTUVWXYZ"):
    CHARS[ch] = 0xBB + i
for i, ch in enumerate("abcdefghijklmnopqrstuvwxyz"):
    CHARS[ch] = 0xD5 + i


def enc(s): return bytes(CHARS[c] for c in s) + b"\xff"
def u16(b, o): return struct.unpack_from("<H", b, o)[0]
def u32(b, o): return struct.unpack_from("<I", b, o)[0]
def fail(msg): sys.exit(f"gen_flag_quest_missions: {msg}")


def refs(rom, value):
    out, p = [], struct.pack("<I", value)
    j = rom.find(p)
    while j != -1:
        out.append(j)
        j = rom.find(p, j + 1)
    return out


def count(rom, table, stride, name_off):
    n = 0
    while ROM <= u32(rom, table - ROM + stride * n + name_off) < ROM + len(rom):
        n += 1
    return n


def odyssey(rom):
    s = rom.find(enc("Talk to me!"))
    table = next((r for r in refs(rom, ROM + s) if r % 4 == 0), None)
    if s < 0 or table is None:
        fail("Odyssey: no table starts with Talk to me!")
    n = count(rom, ROM + table, 16, 0)
    if n < 30:
        fail(f"Odyssey: only {n} quests")
    return ["table = 0x%08X" % (ROM + table), f"maxCount = {n}", "layout = 2",
            "flagsAddr = 0x0202652C", "flagsFirst = 0x900", "flagsCount = 0x1000", "lowFlagsOff = 0xEE0"], n


def rhythm(rom):
    s = rom.find(enc("Crimescene"))
    rec = next((r - 8 for r in refs(rom, ROM + s) if (r - 8) % 4 == 0), None)
    lists = refs(rom, ROM + rec) if rec is not None else []
    if not lists:
        fail("Rhythm: no table of lists starts with Crimescene's")
    at = lists[0]
    tables = []
    while ROM <= u32(rom, at + 4 * len(tables)) < ROM + len(rom):
        tables.append(u32(rom, at + 4 * len(tables)))
    counts = [count(rom, t, 20, 8) for t in tables]
    heads = refs(rom, ROM + rom.find(enc("Main Quests")))
    if len(tables) != 3 or not heads:
        fail(f"Rhythm: {len(tables)} lists, headings {heads}")
    names = [u32(rom, heads[0] + 4 * k) for k in range(3)]
    for k, want in enumerate(("Main Quests", "Daily Quests", "Raid Quests")):
        if rom[names[k] - ROM:names[k] - ROM + len(want) + 1] != enc(want):
            fail(f"Rhythm: heading {k} isn't {want}")
    fmt = lambda xs: "[" + ", ".join("0x%08X" % x for x in xs) + "]"
    return ["table = 0x%08X" % tables[0], f"maxCount = {counts[0]}", "layout = 2",
            "flagsAddr = 0x0203B174", "flagsFirst = 0x900", "flagsCount = 0x1000", "lowFlagsOff = 0xEE0",
            "recordStride = 20", "nameOff = 8", "textOff = 12", "unlockOff = 0", "doneOff = 2",
            "moreTables = " + fmt(tables[1:]), "moreCounts = [" + ", ".join(map(str, counts[1:])) + "]",
            "categoryNames = " + fmt(names)], sum(counts)


GAMES = [
    ("MISSIONS_ODYSSEY", "Pokemon Odyssey (v4.1.1).gba", odyssey),
    ("MISSIONS_RHYTHM", "Pokemon Rhythm (v1.4.0).gba", rhythm),
    ("MISSIONS_RHYTHM", "Pokemon Rhythm (v1.6.0).gba", rhythm),  # the same tables: checked equal, written once
    ("MISSIONS_RHYTHM_V1_7_1", "Pokemon Rhythm (v1.7.1).gba", rhythm),  # two more daily quests, the raid list moved and grown
]


def main():
    if len(sys.argv) < 2:
        fail(__doc__)
    out = [
        "# The MISSIONS tab's flag-list tables (Missions.kt's LAYOUT_FLAG_QUESTS, docs/plans/missions-tab.md): written by",
        "# scripts/gen_flag_quest_missions.py from the players' ROMs - addresses only, the text is read from the ROM.",
    ]
    done = {}
    for name, file, find in GAMES:
        lines, n = find(open(os.path.join(sys.argv[1], file), "rb").read())
        if name in done:
            if done[name] != lines:
                fail(f"{file} doesn't share {name}'s tables")
            continue
        done[name] = lines
        out += ["", f"# {file}: {n} quests.", f"[record.{name}]", "schema = 'gen3_missions'"] + lines
        print(f"{file}: {n} quests")
    text = "\n".join(out) + "\n"
    if "--check" in sys.argv:
        if not os.path.exists(OUT) or open(OUT, encoding="utf-8").read() != text:
            fail(f"{OUT} is stale: rerun without --check")
        return
    open(OUT, "w", encoding="utf-8").write(text)


if __name__ == "__main__":
    main()
