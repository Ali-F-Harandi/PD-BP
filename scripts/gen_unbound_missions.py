#!/usr/bin/env python3
"""Unbound's Mission Log (the MISSIONS tab, docs/plans/missions-tab.md): writes gamedata/gen3/records/missions.toml
from the player's Unbound v2.1.1.1 ROM - addresses and ids only, never the game's text (the app reads that from the ROM).

What it reads, each checked before anything is written:
- the mission table (0x09FB41B4): 84 pointers to 16-byte records, record 0 the story ("A Hero's Journey", var 0x5011);
- the start menu's story line: the game's GetStory(u8 *mapsec, u16 *person, const u8 **text) (a switch on the
  chapter var 0x500C, then flag / var checks), which the app runs on the side (ThumbEval) with VarGet / FlagGet
  answered from the save; checked by its prologue and its literal pool's VarGet.

  python3 scripts/gen_unbound_missions.py "<Unbound (v2.1.1.1).gba>"           # writes the record
  python3 scripts/gen_unbound_missions.py "<Unbound (v2.1.1.1).gba>" --check   # fails if it's stale
"""
import os
import struct
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "gamedata", "gen3", "records", "missions.toml")

ROM = 0x08000000
TABLE = 0x09FB41B4
MAX_COUNT = 84
STORY_VAR = 0x5011           # record 0's var: the story started
CHAPTER_VAR = 0x500C
STORY_FN = 0x09EBF830        # GetStory (Thumb)
VAR_GET = 0x0806E569         # FireRed rev 0's VarGet / FlagGet, CFRU-hooked: the app answers them itself
FLAG_GET = 0x0806E6D1
REMAINING_TEXT = 0x09F560BE  # "\nRemaining: "
REWARD_TEXT = 0x09F560DA     # "Return to {FD}02 to\nreceive your reward!"
# CFRU's expanded flags 0x900-0x18FF and vars 0x5000-0x51FF: fixed EWRAM, the game's GetFlagPointer (0x0806E5C1) and
# GetVarPointer (0x0806E455) asked headless (unbound_missions' README).
FLAGS = (0x0203B174, 0x900, 0x1000)
VARS = (0x0203B374, 0x5000, 0x200)
LOW_FLAGS_OFF = 0xEE0        # SaveBlock1.flags / .vars / .gameStats (FireRed's; TRAINER_CARD_FIRERED)
LOW_VARS_OFF = 0x1000
GAME_STATS_OFF = 0x1200
CAUGHT_OFF = 0x38D           # CFRU's owned flags in SaveBlock1 (CFRU_DEX_FLAGS), by national dex number
RIVAL_NAME_OFF = 0x3A4C      # SaveBlock1.rivalName (FireRed's): the game's {FD}06 in story line 18, checked headless


def u16(b, o): return struct.unpack_from("<H", b, o)[0]
def u32(b, o): return struct.unpack_from("<I", b, o)[0]
def in_rom(p): return ROM <= p < ROM + 0x02000000


def fail(msg):
    sys.exit(f"gen_unbound_missions: {msg}")


def check_story_fn(rom):
    at = STORY_FN - ROM
    if u16(rom, at) != 0xB5F8:  # push {r3-r7, lr}
        fail("GetStory isn't where Unbound v2.1.1.1 keeps it")
    # ldr r7, =VarGet; ldr r0, =chapter var; ... bl
    for k, want in ((4, VAR_GET), (6, CHAPTER_VAR)):
        h = u16(rom, at + k)
        if h >> 11 != 0b01001 or u32(rom, ((at + k + 4) & ~3) + (h & 0xFF) * 4) != want:
            fail(f"GetStory's literal at +{k} isn't 0x{want:X}")


def main():
    if len(sys.argv) < 2:
        fail(__doc__)
    rom = open(sys.argv[1], "rb").read()
    if rom[0xAC:0xB0] != b"BPRE":
        fail("not a BPRE ROM")
    recs = []
    for i in range(MAX_COUNT):
        p = u32(rom, TABLE - ROM + 4 * i)
        if not in_rom(p):
            break
        recs.append(p)
    if len(recs) != MAX_COUNT or u16(rom, recs[0] - ROM + 4) != STORY_VAR or rom[recs[0] - ROM + 11] != 5:
        fail("the mission table isn't where Unbound v2.1.1.1 keeps it")
    check_story_fn(rom)
    out = [
        "# The MISSIONS tab's tables (Missions.kt, docs/plans/missions-tab.md): written by scripts/gen_unbound_missions.py",
        "# from the Unbound v2.1.1.1 ROM - addresses and ids only, the text is read from the player's ROM. The French /",
        "# Italian / Spanish builds keep every one of these at the same address (their words in place).",
        "",
        "[record.MISSIONS_UNBOUND]",
        "schema = 'gen3_missions'",
        f"table = 0x{TABLE:08X}",
        f"maxCount = {MAX_COUNT}",
        f"flagsAddr = 0x{FLAGS[0]:08X}",
        f"flagsFirst = 0x{FLAGS[1]:X}",
        f"flagsCount = 0x{FLAGS[2]:X}",
        f"varsAddr = 0x{VARS[0]:08X}",
        f"varsFirst = 0x{VARS[1]:X}",
        f"varsCount = 0x{VARS[2]:X}",
        f"lowFlagsOff = 0x{LOW_FLAGS_OFF:X}",
        f"lowVarsOff = 0x{LOW_VARS_OFF:X}",
        f"gameStatsOff = 0x{GAME_STATS_OFF:X}",
        f"caughtOff = 0x{CAUGHT_OFF:X}",
        f"rivalNameOff = 0x{RIVAL_NAME_OFF:X}",
        f"remainingText = 0x{REMAINING_TEXT:08X}",
        f"rewardText = 0x{REWARD_TEXT:08X}",
        f"storyFn = 0x{STORY_FN | 1:08X}",
        f"varGet = 0x{VAR_GET:08X}",
        f"flagGet = 0x{FLAG_GET:08X}",
        "",
    ]
    text = "\n".join(out)
    if "--check" in sys.argv:
        if not os.path.exists(OUT) or open(OUT, encoding="utf-8").read() != text:
            fail(f"{OUT} is stale: rerun without --check")
        return
    open(OUT, "w", encoding="utf-8").write(text)
    print(f"wrote {OUT}: {len(recs)} records")


if __name__ == "__main__":
    main()
