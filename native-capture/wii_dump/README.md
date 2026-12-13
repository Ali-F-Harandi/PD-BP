# wii_dump: headless Dolphin for Wii fixtures

`nds_dump` / `n3ds_dump`'s twin for Wii discs (docs/plans/battle-revolution.md). It links Dolphin's own libraries from
`third_party/dolphin` (tag 2609b) and boots a disc with no window: on the Mac through Dolphin's Metal renderer (no window
needed, ~5 ms a frame), so it needs no GPU setup, Android or Docker.

```bash
git submodule update --init third_party/dolphin
# Dolphin's Externals: all but the ones a headless build leaves out (one at a time: a parallel update races).
cd third_party/dolphin && git config -f .gitmodules --get-regexp '\.path$' | awk '{print $2}' | tr -d '\r' \
  | grep -v -E '^Externals/(Qt|FFmpeg-bin|wil|mGBA/mgba|gtest)$' \
  | xargs -I{} git submodule update --init --depth 1 {} && cd -
native-capture/wii_dump/build.sh
native-capture/wii_dump/build/Binaries/wii_dump DISC USERDIR [--video Metal|Null] [--state FILE] < script.txt
```

`build.sh` runs Dolphin's own CMake with `hook.cmake` as `CMAKE_PROJECT_INCLUDE`, which adds the `wii_dump` target
(`src/wii_dump.cmake`) after Dolphin's, so Dolphin's tree is untouched. It also builds Dolphin's `dolphin-tool`
(`dolphin-tool verify -i DISC`, `header`, `convert`). The build links Dolphin's `Data/Sys` where Dolphin looks for it:
without it no game settings load (`GameSettings/RPBE01.ini`), and Battle Revolution draws its text with letters missing.

`USERDIR` is Dolphin's user folder for the run: its emulated NAND, where a game's save sits at
`Wii/title/00010000/<game id in hex>/data/` (Battle Revolution: `.../52504245/data/GeniusPbr/PbrSaveData`, 3,670,016
bytes, plus `banner.bin`). Give it a scratch folder; copy a save's `data` folder there first to play from it. The
settings are the same every run: one CPU thread, the clock fixed at 2025-11-24, no sound out, no speed limit, the Wii set
to 16:9 and English, Wii Remote 1 emulated. `--state FILE` boots straight into a Dolphin state.

## Script commands

One per line from stdin; `#` starts a comment. Numbers take `0x` hex. A frame is a presented one (Dolphin's frame
advance), so a loading screen that presents nothing counts as one.

Keys are the Wii Remote's, joined with commas (`A,B`) or `NONE`: `A B 1 2 PLUS MINUS HOME`, the D-pad as seen held
sideways (`UP DOWN LEFT RIGHT`: the remote's own up points left) or upright (`WUP WDOWN WLEFT WRIGHT`).

| Command | What it does |
| --- | --- |
| `wait N` | Runs N frames with the held keys. |
| `keys K` | Holds K from now on (`keys NONE` lets go). |
| `press K` / `hold K N` | K for 2 frames (or N), then 2 without. |
| `point X Y` / `point` | Aims the pointer (-1..1 each way, `0 0` the middle, Y up) / takes it off the screen. Off at start. |
| `shot FILE` / `shots PREFIX EVERY COUNT` | The frame as a PNG (Dolphin's screenshot, at the internal resolution: 875x480 in 16:9). |
| `dump DIR` | `mem1.bin` (24 MB, 0x80000000) and `mem2.bin` (64 MB, 0x90000000). |
| `peek8/16/32 ADDR`, `poke8/16/32 ADDR V` | Memory by virtual address (big-endian, as the game sees it). |
| `hex ADDR [LEN]` | LEN bytes (0x40) as 16-byte lines. |
| `search32 V [MAX]` | Every aligned word equal to V in both RAMs (64 at most). |
| `savestate FILE` / `loadstate FILE` | A Dolphin state (the NAND isn't in it). |
| `frames` | Frames stepped, and VI fields. |
| `bench N` | N frames flat out, then ms a frame. |
| `echo TEXT` | Prints TEXT. |

`WII_DUMP_LOG=N` prints Dolphin's log at level N (1: the game's own OSReport lines, 3: warnings).

## Battle Revolution, first run (2026-11-25)

The disc boots to the wrist-strap screen; A, the title, A twice, then a lesson on holding the remote, pointer first: it
waits for the pointer (`point 0 0`). Its next screen (three panels marked with a face, ♀ and ♂) is the pointer lesson:
it wants the top panel, the highlighted one, and ignores A anywhere else; its text shows only after a moment. Then the
menu (COLOSSEUM MODE, DS BATTLE MODE, OPTIONS), four save files, the name on a phone-style pad (each panel opens a row of
its letters), YES, a long welcome (a Rental Pass is picked there), and the hub's menu, whose clipboard is SAVE > SAVE
GAME. A save made that way (name PAW, play time 0:04) is in `~/Downloads/Game ROMs & Emulation/wii/saves/RPBE01/`; on
a clean NAND it shows under CONTINUE > File 1.

## Battle fixtures

`cut_fixture.py DUMP_DIR OUT_DIR` cuts a battle fixture out of a `dump` folder: only the regions the battle reads
follow (`regions.txt`, `<address>.bin`, ~48 KB, no game code), so a fixture can be committed where a whole dump (88 MB)
can't. `read_battle.py FOLDER` prints the battle from either (docs/plans/battle-revolution.md has the map).
